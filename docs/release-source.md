# 配布するバイナリとソースの対応

配布物の画像については、[収録先と出所の照合手順](release-images.md)も参照してください。

udi-subclipse は、[Subclipse](https://github.com/subclipse/subclipse) のフォークです。
フォークでの変更は [updateit-co-jp/udi-subclipse](https://github.com/updateit-co-jp/udi-subclipse) のコミット履歴で確認できます。
EPL 対象部分には [Eclipse Public License 1.0](../LICENSE.md) が適用されます。
同梱される第三者のコード・画像等は、それぞれの通知・ライセンスに従います。

## 入手する人

- **リリース**: ダウンロードした更新サイト ZIP の[リリースページ](https://github.com/updateit-co-jp/udi-subclipse/releases)を開き、同じタグに付いている **Source code (zip)** または **Source code (tar.gz)** を取得してください。複数の plug-in を含む更新サイトは、単独の plug-in のバージョンではなくリリースタグから特定します。
- **CI の成果物**: ZIP をダウンロードした [Actions の実行](https://github.com/updateit-co-jp/udi-subclipse/actions)で、実行対象のコミットを開いてください。最新の `master` ではなく、その SHA のソースが対象です。
- **別のサイトやミラー**: 配布元の表示から、このフォークのリリースタグまたはコミットを特定してください。わからない場合は、リポジトリ、タグまたは SHA、更新サイト ZIP の名前を配布元に確認してください。

## 配布する人

1. 配布するバイナリを作ったこのフォークのコミット SHA を記録します。EPL 対象の修正とビルドに使ったソースをそのコミットから取得できることを確認します。
2. リリースタグをそのコミットに固定し、同じリリースにバイナリと対応ソースの入手先を掲載します。GitHub が同じタグから生成するソースアーカイブを利用できます。別ビルドの ZIP を添付したり、公開済みタグを付け替えたりしないでください。
3. p2 サイトやミラーを単独で公開する場合も、公開されたサイトから該当するリリースタグまたはコミットのソースに到達できるようにします。パッケージ内の About とライセンス案内、第三者の原文や出所の表示を確認します。

参考: [EPL 1.0 §3](https://www.eclipse.org/legal/epl/epl-v10.html) ・ [GitHub リリースとタグのソースアーカイブ](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)
