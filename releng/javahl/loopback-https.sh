# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

start_https_fixture() {
    local root=$1
    local -x HOME=$1
    local httpd=${JAVAHL_TEST_HTTPD:-/usr/sbin/apache2}
    local modules=${JAVAHL_TEST_MODULES:-/usr/lib/apache2/modules}
    [[ $EUID != 0 ]] || { echo 'Run the HTTPS test without root privileges.' >&2; return 1; }
    [[ -x "$httpd" && -d "$modules" ]] || { echo 'Apache HTTP Server or module directory missing.' >&2; return 1; }
    modules=$(realpath -e -- "$modules")
    case "$root$modules" in
        *[[:cntrl:]]*|*'"'*|*'$'*|*'\'*) echo 'Unsupported path in temporary HTTP Server configuration.' >&2; return 1 ;;
    esac

    # Listen only on loopback. Some Subversion clients use the first localhost address only.
    https_port=$(python3 - "$root/listen.conf" <<'PY'
import ipaddress, socket, sys
addresses = {item[4][0] for item in socket.getaddrinfo("localhost", 0, type=socket.SOCK_STREAM)}
if not addresses or any(not ipaddress.ip_address(host).is_loopback for host in addresses):
    raise SystemExit("localhost must resolve exclusively to loopback")
first = sorted(addresses)[0]
with socket.socket(socket.AF_INET6 if ":" in first else socket.AF_INET) as probe:
    probe.bind((first, 0))
    port = probe.getsockname()[1]
with open(sys.argv[1], "w", encoding="ascii") as output:
    for host in sorted(addresses):
        print("Listen", ("[" + host + "]" if ":" in host else host) + ":" + str(port), file=output)
print(port)
PY
    )
    mkdir "$root/empty-docroot" "$root/svn-config"
    cat > "$root/tls.ext" <<'EOF'
basicConstraints=critical,CA:FALSE
subjectAltName=DNS:localhost
extendedKeyUsage=serverAuth
EOF
    openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=JavaHL fixture' \
        -addext 'basicConstraints=critical,CA:TRUE' -keyout "$root/ca.key" -out "$root/ca.crt" \
        2>"$root/keygen.log" &&
    openssl req -new -newkey rsa:2048 -nodes -subj '/CN=localhost' \
        -keyout "$root/server.key" -out "$root/server.csr" 2>>"$root/keygen.log" &&
    openssl x509 -req -days 1 -CA "$root/ca.crt" -CAkey "$root/ca.key" -set_serial 2 \
        -extfile "$root/tls.ext" -in "$root/server.csr" -out "$root/server.crt" 2>>"$root/keygen.log" || {
        cat "$root/keygen.log" >&2; return 1;
    }
    openssl rand -hex 24 > "$root/test-password"
    local hash
    hash=$(openssl passwd -6 -stdin < "$root/test-password")
    printf 'fixture:%s\n' "$hash" > "$root/users"
    cat > "$root/svn-config/servers" <<EOF
[global]
ssl-authority-files = $root/ca.crt
ssl-trust-default-ca = no
store-passwords = no
store-auth-creds = no
EOF
    cat > "$root/server.conf" <<EOF
ServerRoot "$root"
DefaultRuntimeDir "$root"
DocumentRoot "$root/empty-docroot"
PidFile "$root/httpd.pid"
ServerName localhost
Include "$root/listen.conf"
LoadModule mpm_event_module "$modules/mod_mpm_event.so"
LoadModule authn_core_module "$modules/mod_authn_core.so"
LoadModule authn_file_module "$modules/mod_authn_file.so"
LoadModule authz_core_module "$modules/mod_authz_core.so"
LoadModule authz_user_module "$modules/mod_authz_user.so"
LoadModule auth_basic_module "$modules/mod_auth_basic.so"
LoadModule ssl_module "$modules/mod_ssl.so"
LoadModule dav_module "$modules/mod_dav.so"
LoadModule dav_svn_module "$modules/mod_dav_svn.so"
ErrorLog "$root/error.log"
CustomLog "$root/access.log" "%m %>s %u %{SSL_PROTOCOL}x"
SSLEngine on
SSLSessionCache none
SSLCertificateFile "$root/server.crt"
SSLCertificateKeyFile "$root/server.key"
<Directory />
    Require all denied
</Directory>
<Location /svn>
    DAV svn
    SVNPath "$root/local-repository"
    AuthType Basic
    AuthName "JavaHL loopback test"
    AuthBasicProvider file
    AuthUserFile "$root/users"
    Require user fixture
</Location>
EOF
    "$httpd" -X -f "$root/server.conf" > "$root/startup.log" 2>&1 &
    httpd_pid=$!
    local i
    for ((i=0; i<100; ++i)); do
        kill -0 "$httpd_pid" 2>/dev/null || break
        if curl -q --silent --noproxy '*' --max-time 1 --cacert "$root/ca.crt" \
                -o /dev/null -w '%{http_code}\n' "https://localhost:$https_port/svn" | grep -qx 401; then
            return 0
        fi
        sleep 0.05
    done
    echo 'HTTPS fixture not ready or anonymous access did not require authentication.' >&2
    cat "$root/startup.log" >&2
    if [[ -f "$root/error.log" ]]; then tail -10 "$root/error.log" >&2; fi
    return 1
}

verify_https_fixture() {
    local log=$1/access.log
    if ! grep -Eq '^MERGE 200 fixture TLSv[0-9.]+$' "$log" ||
            ! grep -Eq '^REPORT 200 fixture TLSv[0-9.]+$' "$log"; then
        echo 'Missing an authenticated DAV write or update over TLS in the test server log.' >&2
        return 1
    fi
    echo 'PASS: authenticated JavaHL DAV write and update over loopback HTTPS'
}
