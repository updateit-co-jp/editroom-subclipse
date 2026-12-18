# 配布するバイナリとソースの対応

配布物の画像については、[収録先と出所の照合手順](release-images.md)も参照してください。

udi-subclipse は、[Subclipse](https://github.com/subclipse/subclipse) のフォークです。
フォークでの変更は [updateit-co-jp/udi-subclipse](https://github.com/updateit-co-jp/udi-subclipse) のコミット履歴で確認できます。
EPL 対象部分には [Eclipse Public License 1.0](../LICENSE.md) が適用されます。
同梱される第三者のコード・画像等は、それぞれの通知・ライセンスに従います。

## UI に残る旧 Eclipse の表示

UI 内の [4 つのソースファイル](../bundles/subclipse.ui/src/org/tigris/subversion/subclipse/ui/internal/)（`ContainerCheckedTreeViewer.java`、`GlobalRefreshResourceSelectionPage.java`、`TeamAction.java`、`Utils.java`）には、[取り込み時](https://github.com/subclipse/subclipse/commit/4865a370b6cbcf69eed49485703697555c04e454)から IBM ほかの著作権表示と Common Public License 1.0 への参照があります。

[CPL 1.0 本文](../bundles/subclipse.ui/about_files/cpl-v10.html)は、ヘッダーが参照する [Eclipse 公表版](https://www.eclipse.org/legal/cpl/cpl-v10.html)を、EPL を後継版とする 2009 年の注記も含めて収録したものです。導入後は、Eclipse の［インストール詳細］→［プラグイン］で `org.tigris.subversion.subclipse.ui` を選び、プラグイン情報から参照できます。既存の権利表示や適用条件を変更するものではありません。

## 入手する人

- **リリース**: ダウンロードした更新サイト ZIP の[リリースページ](https://github.com/updateit-co-jp/udi-subclipse/releases)を開き、同じタグに付いている **Source code (zip)** または **Source code (tar.gz)** を取得してください。複数の plug-in を含む更新サイトは、単独の plug-in のバージョンではなくリリースタグから特定します。
- **CI の成果物**: ZIP をダウンロードした [Actions の実行](https://github.com/updateit-co-jp/udi-subclipse/actions)で、実行対象のコミットを開いてください。最新の `master` ではなく、その SHA のソースが対象です。
- **別のサイトやミラー**: 配布元の表示から、このフォークのリリースタグまたはコミットを特定してください。わからない場合は、リポジトリ、タグまたは SHA、更新サイト ZIP の名前を配布元に確認してください。

## 配布する人

1. 配布するバイナリを作ったこのフォークのコミット SHA を記録します。EPL 対象の修正とビルドに使ったソースをそのコミットから取得できることを確認します。
2. リリースタグをそのコミットに固定し、同じリリースにバイナリと対応ソースの入手先を掲載します。GitHub が同じタグから生成するソースアーカイブを利用できます。別ビルドの ZIP を添付したり、公開済みタグを付け替えたりしないでください。
3. p2 サイトやミラーを単独で公開する場合も、公開されたサイトから該当するリリースタグまたはコミットのソースに到達できるようにします。パッケージ内の About とライセンス案内、第三者の原文や出所の表示を確認します。

参考: [EPL 1.0 §3](https://www.eclipse.org/legal/epl/epl-v10.html) ・ [GitHub リリースとタグのソースアーカイブ](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)

## プラグイン内のEPL 1.0とアダプターJARの通知

Eclipse の「インストール詳細」にある各プラグインの About から、EPL 対象部分について、同じバンドル内の原文をオフラインで参照できます。Client Adapter と同梱 JavaHL アダプターの About では、別々に組み込んでいる上流の Apache 2.0 JAR の版、上流の固定ソース、SHA-256、原文も確認できます。上流の照合先は JAR 内の POM とパスを確認したもので、同一バイナリを再現できたという意味ではありません。この2点の JAR と対応する固定ソースツリーには独立した NOTICE はありません。別途同梱される SVNKit、JavaHL JNI/libsvn、画像の通知・配布条件は変更しません。
