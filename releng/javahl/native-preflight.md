# Windows / macOS 用 JavaHL の同梱前検査

[Issue #2](https://github.com/updateit-co-jp/udi-subclipse/issues/2) 向け。対象 OS でロードする前に、フラグメントに入れる**動的リンク構成のファイル**の取り違えを調べる。Linux でも Python 3.9 以降の標準ライブラリだけで実行できる。配布物をダウンロード・展開・実行する機能はない。

OS・CPU ごとに、署名・ハッシュと再配布条件を確認した JNI と依存ライブラリを **1 階層のディレクトリ** に用意する。別のディレクトリを指すリンクやシンボリックリンクは使わない。実行時に使う名前の実ファイルを揃える。macOS では各ファイルの `LC_ID_DYLIB` は1件だけで、自身または同一バイトの実ファイルを指す必要がある。

```bash
python3 releng/javahl/preflight_native.py win32-x86_64 /path/to/windows-x64
python3 releng/javahl/preflight_native.py macosx-aarch64 /path/to/macos-arm64
python3 releng/javahl/preflight_native.py macosx-x86_64 /path/to/macos-intel
```

- Windows: `libsvnjavahl-1.dll` と `libsvn_client-1.dll` を必須とし、他の DLL も含めて [PE32+ / x86_64 の DLL](https://learn.microsoft.com/en-us/windows/win32/debug/pe-format) かを調べる。Windows ARM64 ネイティブ用ではない。
  - 各 DLL の通常のインポートと遅延インポート（RVA 形式）を読み取り、同じフォルダーの実ファイル名と大文字・小文字を区別せず照合する。JNI の直接の依存だけではなく、同梱したすべての DLL を調べる。参照元、通常（`missing import`）か遅延（`missing delay-load`）か、欠落した名前を最初のエラーに表示する。
  - OS 側にあると想定する名前は [`WINDOWS_SYSTEM`](preflight_native.py) と [Windows API セット](https://learn.microsoft.com/en-us/windows/win32/apiindex/windows-apisets)（`api-ms-win-` / `ext-ms-win-`）に限定する。この検査はホストの PATH を検索しない。実際の対象 OS・SDK で別のシステム DLL が必要なら、出所を確認してこの一覧を見直す。エラーを消すために OS や開発環境の DLL をそのままコピーしない。
  - 名前をコード内で組み立てて読み込む DLL、エクスポートの転送、個々の関数の有無、Windows がどのファイルを選択するかは確認しない。検査で参照が見つからないファイルも、不要とは判断できない。
- macOS: `libsvnjavahl-1.dylib` または `libsvnjavahl-1.jnilib` と `libsvn_client-1.*dylib` を必須とする。CPU 別の薄い [Mach-O](https://github.com/apple-oss-distributions/xnu/blob/main/EXTERNAL_HEADERS/mach-o/loader.h) を対象とする。システムの `/usr/lib/` と `/System/Library/` 以外の参照は、同じディレクトリ内のファイル名を `@loader_path/` で指定するか、`LC_RPATH` を `@loader_path` とした上で `@rpath/` を使う。ビルド環境の `/opt/local/` 等を参照していたら不合格。配布用に参照先を調整した場合は最終版の署名も別に検証する。
- 失敗時は原因を標準エラーに出して非ゼロ終了する。成功はヘッダー検査の範囲に限る。配下のサブディレクトリ、バージョン・署名・ライセンス、実際の読み込み元や SVN 操作は判定しない。静的リンクと Universal バイナリは対象外。

## ビルドと実機確認の区別

Apache Subversion [1.15.0 の対応表](https://subversion.apache.org/docs/release-notes/1.15.html#cmake) では CMake 単体で JavaHL はビルドできない。[JavaHL の手順](https://github.com/apache/subversion/blob/1.15.0/subversion/bindings/javahl/README) に従い Windows では Visual Studio の `__JAVAHL__` ターゲット（この版の vcproj 方式は非推奨）、macOS では Autoconf の `--enable-javahl` と `make javahl`、JUnit を設定した `make check-javahl` を使用する。

配布前に対象 OS・CPU の実 Eclipse で、外部 JavaHL なし／同版ありの両方で JNI と libsvn の実際のロード元を確認する。版の表示だけではシステム側を使っていないことは証明できない。ローカルでチェックアウト・更新・コミット、既存作業コピー形式の維持、HTTPS 認証、依存ファイル欠落時の案内を別途確認する。

検査自体の回帰テスト: `python3 -B releng/javahl/test_preflight_native.py`。実行可能なライブラリは不要。
