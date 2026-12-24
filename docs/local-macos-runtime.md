# Apple Silicon 実機でリリース候補を検証する

macOS Sequoia 15 以降の Apple Silicon で、GitHub に self-hosted runner を登録せず、リリース CI の macOS arm64 用の2つの試験だけを実施できます。Intel Mac の試験や GitHub Actions のステータスは変わりません。

初回に Git、Python 3.13（`python3.13`）、arm64 の Temurin JDK 21・25、GitHub CLI を用意し、`gh auth login` で公開 Actions artifact の読み取りができる状態にします。必要に応じて JDK のホームを `JAVA21_HOME` と `JAVA25_HOME` で指定できます。既存の Eclipse や SVN 作業コピーは不要です。Eclipse の公式配布元、依存先の p2 リポジトリ、GitHub に接続します。

GUI にログインして画面をロックせず、ローカルのターミナルで実行してください。後半は実際のマウス・キー入力とシステムのクリップボードを使います。専用テストユーザーを推奨します。試験中は別のウィンドウに切り替えず、入力が届かない場合は、macOS「システム設定 → プライバシーとセキュリティ → アクセシビリティ」で、テストに使用するターミナル／Java に必要な入力許可があるか確認します。AppleScript は使用しません。

このリポジトリを clone し、対象のリリースタグを取得した状態で、ルートから以下を1回実行します。引数はタグを push した **Build の Run ID** です。リランして別タグ・別コミットになった候補に、古い結果は流用しません。

```sh
bash releng/javahl/test-local-mac-arm64.sh BUILD_RUN_ID
```

指定の run から統合 p2 artifact を取得し、候補のコミットをリリースタグと、ZIP の SHA-256 を artifact の記録と照合します。Eclipse 4.36／JDK 21 で新規導入・同梱 JavaHL・外部ライブラリにフォールバックしないことを確認し、Eclipse 4.42／JDK 25 で Team Commit の初回入力と日本語貼り付けを確認します。2つとも合格した時だけ終了コード 0 と `PASS LOCAL macOS arm64` を返します。それ以外は未合格です。環境やダウンロードのエラーも製品不具合と区別してログを確認してください。

冒頭に表示される専用ディレクトリの `result.txt` に Run ID・タグ・コミット・ZIP の SHA-256 が、`javahl.log` と `commit-input.log` に各試験の出力が残ります。成功時は SDK やワークスペースを削除します。失敗時は診断用に保持するため、確認後に試験専用ディレクトリのみ削除してください。ディスクイメージがマウント中との通知があれば、先に取り出します。
