# GitHub Pages の配布ガイドを更新する

このブランチのルートが `https://updateit-co-jp.github.io/editroom-subclipse/` の公開元です。
トップと `install/` は安定版向けの案内、`prerelease/` は評価版の案内です。Eclipse に登録する安定版 URL は `updates/stable/`、評価版 URL は `updates/preview/` です。それぞれから公開済みの版固定の統合 p2 `updates/<tag>/` を参照します。既存の `updates/<tag>/<variant>/` は旧配布向けの版固定 URL として保持します。

## 次の版を追加するとき

1. タグの Release が公開済みで、表示する配布区分と動作要件がリリースノートと一致していることを確認します。CI・Draft のみの配布物は載せません。
2. 既存の版別ディレクトリは上書きせず、新しい統合配布の `updates/<tag>/` を作成します。安定版の `updates/stable/`、評価版の `updates/preview/` は、それぞれ同じ配布区分で公開確認できた版の固定先だけに向けます。
3. `compositeContent.xml` と `compositeArtifacts.xml` の唯一の `child` は、版固定先では同一の正式な Release ZIP を `jar:https://…/releases/download/<tag>/<asset>.zip!/` 形式で参照します。安定版・評価版の共通入口では `../<tag>/` を参照します。ZIP 内の JAR やネイティブバイナリをこのブランチに複製しません。`p2.index` とブラウザ用の `index.html` も一緒に置きます。
4. トップと導入ガイドには安定版だけを案内し、未公開の場合はその旨を明示します。評価版の配布物は専用ページから案内し、安定版と評価版を同じ自動更新ルートにしません。評価版の URL は据え置きますが、入れ替えはアンインストール・再起動後の新規導入とし、上書きや過去版の互換性は案内しません。変更時は対象 OS、実行テストの結果（SKIP は未検証と明記）、JAR 未署名の案内、ZIP・SHA-256 のリンク、共通ナビゲーションを確認してください。
5. 公開された ZIP を匿名で取得し、同じ Release の `.sha256` と照合します。クリーンな対応 Eclipse で、テスト配信した索引から本体だけ、および対象環境の JavaHL を追加した構成を新規導入し、別の OS・CPU 向けのライブラリが入らないことを確認します。ブラウザでのリンク確認や p2 の一覧取得だけでは成果物の導入試験になりません。
6. Pages の反映後、最終の公開 HTTPS URL でも新規の Eclipse プロファイルに導入し、インストール済みの機能・版を確認します。アーカイブでの導入手順・実体とモバイル表示も確認してください。

## 製品アイコンとバナーを更新する

`mark.svg` の原稿は `master` の [`releng/icon-source/udi-subclipse/`](https://github.com/updateit-co-jp/editroom-subclipse/tree/master/releng/icon-source/udi-subclipse) にあります。同じファイルをコピーし、トップに直接書いたマークも同じ図形にそろえます。SNS 共有用の `banner.png` は、サイトの名称を入れた [`artwork/banner.svg`](artwork/banner.svg) を 1280×640 で書き出します。アプリや配布物側の名称と揃える必要はありません。英語トップの SNS 共有用画像は [英訳バナーの SVG](artwork/banner-en.svg) から `en/banner.png` に同じ 1280×640 で書き出します。日本語版の SVG と PNG は別のままにします。SVG の指定フォントは Noto Sans CJK JP です。Firefox ESR を使う場合も、リポジトリのルートから下記のように書き出せます（書き出し専用のプロファイルを使用します）。

```sh
profile=$(mktemp -d /var/tmp/subclipse-banner.XXXXXX)
firefox-esr --headless --profile "$profile" --window-size 1280,640 --screenshot "$PWD/en/banner.png" "file://$PWD/artwork/banner-en.svg"
```

書き出した画像を表示し、文字やマークが切れたり重なったりしていないこと、日英トップの `og:image` がそれぞれの PNG を参照していることを確認してください。

## 日本語と英語の案内を一緒に更新する

日本語を正本とし、トップ、`install/`、`prerelease/` を変更するときは `en/` 以下の同じページにも反映します。現行の `updates/stable/`・`updates/preview/` のブラウザ向け説明は、それぞれ `en/update-sites/stable/`・`en/update-sites/preview/` が英訳です。Eclipse に登録する URL、p2 メタデータ、版固定の過去の配布先は共通のままです。`en/` を配布 URL に加えないでください。ビルドやブラウザでの自動翻訳は不要です。

1. 本文・表・注意点・ページタイトル・説明・リンクを日英で照合します。版番号、動作要件、テスト未実施の扱い、アーカイブとチェックサムのリンクは特に確認してください。
2. ページを追加するときは、両言語のヘッダーに同じ内容のページへの切替を、head に日英双方の `rel="alternate"` を設定し、`tests/test_english_pages.py` の `PAIRS` に組を追加します。
3. `python3 -B -m unittest discover -s tests -v` で、プロジェクト配下の内部リンク・アンカー、配布 URL、言語切替、日英の項目・公開版番号を検査します。日本語の本文・説明・ラベルが変わった場合は、英訳を確認してから、テストが期待値として示すハッシュを英語 HTML 冒頭の `JA text reviewed` に記録します。ハッシュは原文の更新の検知用で、翻訳の正しさを判定するものではありません。
