# GitHub Pages の配布ガイドを更新する

このブランチのルートが `https://updateit-co-jp.github.io/udi-subclipse/` の公開元です。
トップと `install/` は日本語ガイド、`updates/<tag>/<variant>/` は Eclipse が利用する版固定 p2 更新サイトです。

## 次の版を追加するとき

1. タグの Release が公開済みで、表示する配布区分と動作要件がリリースノートと一致していることを確認します。CI・Draft のみの配布物は載せません。
2. 既存の版別ディレクトリは上書きせず、新しい `updates/<tag>/<variant>/` を作成します。標準版と Linux 同梱版は別に扱います。該当版にない種類を推測で追加しないでください。
3. `compositeContent.xml` と `compositeArtifacts.xml` の唯一の `child` は、同一の正式な Release ZIP を `jar:https://…/releases/download/<tag>/<asset>.zip!/` 形式で参照します。ZIP 内の JAR やネイティブバイナリをこのブランチに複製しません。`p2.index` とブラウザ用の `index.html` も一緒に置きます。
4. トップ・導入ガイドの案内、比較根拠、対象 OS、ZIP・SHA-256 のリンクと全ページの共通ナビゲーションを確認します。安定版と開発版を同じ自動更新ルートにしないでください。
5. 公開された ZIP を匿名で取得し、同じ Release の `.sha256` と照合します。クリーンな対応 Eclipse で、テスト配信した索引から本体と Linux JavaHL をそれぞれ新規導入します。ブラウザでのリンク確認や p2 の一覧取得だけでは成果物の導入試験になりません。
6. Pages の反映後、最終の公開 HTTPS URL でも新規の Eclipse プロファイルに導入し、インストール済みの機能・版を確認します。アーカイブでの導入手順・実体とモバイル表示も確認してください。
