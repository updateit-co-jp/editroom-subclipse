# GitHub Pages の配布ガイドを更新する

このブランチのルートが `https://updateit-co-jp.github.io/udi-subclipse/` の公開元です。
トップと `install/` は安定版向けの案内、`prerelease/` は評価版の案内です。評価版で Eclipse に登録する URL は `updates/preview/` です。そこから公開済みの版固定の統合 p2 `updates/<tag>/` を参照します。既存の `updates/<tag>/<variant>/` は旧配布向けの版固定 URL として保持します。

## 次の版を追加するとき

1. タグの Release が公開済みで、表示する配布区分と動作要件がリリースノートと一致していることを確認します。CI・Draft のみの配布物は載せません。
2. 既存の版別ディレクトリは上書きせず、新しい統合配布の `updates/<tag>/` を作成します。評価版の `updates/preview/` は公開確認できた版の固定先だけに向けます。
3. `compositeContent.xml` と `compositeArtifacts.xml` の唯一の `child` は、版固定先では同一の正式な Release ZIP を `jar:https://…/releases/download/<tag>/<asset>.zip!/` 形式で参照します。評価版の入口では `../<tag>/` を参照します。ZIP 内の JAR やネイティブバイナリをこのブランチに複製しません。`p2.index` とブラウザ用の `index.html` も一緒に置きます。
4. トップと導入ガイドには安定版だけを案内し、未公開の場合はその旨を明示します。評価版の配布物は専用ページから案内し、安定版と評価版を同じ自動更新ルートにしません。評価版の URL は据え置きますが、入れ替えはアンインストール・再起動後の新規導入とし、上書きや過去版の互換性は案内しません。変更時は対象 OS、ZIP・SHA-256 のリンク、共通ナビゲーションを確認してください。
5. 公開された ZIP を匿名で取得し、同じ Release の `.sha256` と照合します。クリーンな対応 Eclipse で、テスト配信した索引から本体だけ、および対象環境の JavaHL を追加した構成を新規導入し、別の OS・CPU 向けのライブラリが入らないことを確認します。ブラウザでのリンク確認や p2 の一覧取得だけでは成果物の導入試験になりません。
6. Pages の反映後、最終の公開 HTTPS URL でも新規の Eclipse プロファイルに導入し、インストール済みの機能・版を確認します。アーカイブでの導入手順・実体とモバイル表示も確認してください。

## 製品アイコンとバナーを更新する

`mark.svg` と `banner.png` の原稿は `master` の [`releng/icon-source/udi-subclipse/`](https://github.com/updateit-co-jp/udi-subclipse/tree/master/releng/icon-source/udi-subclipse) にあります。原稿を直してからこのブランチに反映します。`mark.svg` は同じファイルをコピーし、SNS 共有用の `banner.png` は `banner.svg` を 1280×640 で書き出します。トップの大きなマークは `index.html` に直接書いた `mark.svg` と同じ図形です。
