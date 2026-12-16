# JavaHL 同梱候補の事前検査（Linux x86_64）

Eclipse に組み込む前に、出荷候補の JavaHL API JAR、JNI、本体 libsvn の組み合わせを検証する。JDK 21、Bash、coreutils と `/proc` が必要。旧版の切り分けにも同じ手順を使える。

署名とハッシュを検証した成果物を隔離したディレクトリに展開し、リポジトリのルートから以下を実行する。ネイティブコードをロードするため、出所を確認したファイルだけを指定すること。

```bash
export JAVA_HOME=/path/to/jdk-21
bash releng/javahl/smoke-linux.sh 1.15.0 \
  /path/to/java/svn-javahl.jar \
  /path/to/native/libsvnjavahl-1.so \
  /path/to/native/libsvn-directory
```

任意の HTTPS 試験では、上のコマンドの末尾に `--https` を付ける。通常の 4 引数だけならサーバーは起動しない。

- 追加要件は非 root ユーザー、Python 3、OpenSSL、curl、Apache HTTP Server 2.4（event MPM、SSL、Basic 認証、DAV、`mod_dav_svn`）。Debian 系の `/usr/sbin/apache2` と `/usr/lib/apache2/modules` を既定とし、別の場所では `JAVAHL_TEST_HTTPD` と `JAVAHL_TEST_MODULES` で実行ファイルとモジュールディレクトリを指定する。
- 一時ディレクトリにテスト用 CA、サーバー証明書、認証情報、FSFS リポジトリーを作成。接続先はループバックだけに制限する。証明書検証を有効にしたまま、匿名では認証を要求されること、認証した JavaHL の書き込みと更新が TLS 経由であることを確認する。終了時にテストサーバーを停止し、一時ディレクトリを削除する。
- HTTPS の合格条件はコマンドの終了コード 0 と最終行の `PASS: authenticated JavaHL DAV write and update over loopback HTTPS`。外部サービス、プロキシ、認証 UI の試験は別途必要。

両方式の共通項目：

- JAR の `Bundle-Version`、JNI のビルド版、実際に読み込まれた libsvn の版が指定版と一致することを確認する。
- JavaHL JNI は指定ファイルそのものを、動的 libsvn は指定ディレクトリ内を使ったことをプロセスのメモリマップで確認する。同じ版でも、別の場所の libsvn を読み込んだ場合は不合格。APR、glibc 等の依存は環境にあるものも利用できる。静的リンク構成はこの検査の対象外。
- 一時的なローカル FSFS リポジトリを使い、初期コミット、2作業コピーのチェックアウト、変更状態の取得、差分、コミット、もう一方の作業コピーの更新が通ることを確認する。新規作業コピーの形式が31であることも検査する。
- 全条件を満たすと `PASS` を表示して終了する。版違い・依存不足・取り違え等は終了ステータスが非ゼロになる。既存リポジトリや既存設定は変更せず、アーカイブの取得やファイルのインストールもしない。

この検査は Eclipse/p2 への組み込み、OS別の再配布可否、HTTPS 認証、他の Linux ディストリビューションでの動作を保証しない。次は Linux 用の OSGi バンドルと p2 更新サイトに組み込み、クリーンな Eclipse の Team 操作で JavaHL が選択されること、実際のロード元、既存作業コピーの読み書きを確認する。
