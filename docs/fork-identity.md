# Eclipse の製品 ID と導入時の注意

| 製品 | Eclipse p2 の本体 ID |
| --- | --- |
| 本家 Subclipse | `org.tigris.subversion.subclipse.feature.group` |
| editroom-subclipse の導入項目 | `jp.updateit.subclipse.install.feature.group` |
| editroom-subclipse の内部本体 | `jp.updateit.subclipse.feature.group` |

editroom-subclipse は本家の更新として配布せず、別製品として導入します。標準の導入は [README のインストール手順](../README.md#インストール)を参照してください。同じ Eclipse での本家との併設は、共有アダプターの解決や Team プロバイダーの競合を含め、対応範囲外です。本家の設定やプロジェクトの Team 紐付けを自動で書き換えないため、別の Eclipse とワークスペースで導入を確認してください。

Java のソースパッケージも `org.tigris.subversion.subclipse.*` から `jp.updateit.subclipse.*` に変更しています。共有のクライアントアダプター API(`org.tigris.subversion.clientadapter`)、JavaHL バンドル、`com.collabnet.subversion.merge` のパッケージ、Subversion のリポジトリー・作業コピー形式は、この変更の対象外です。Windows/macOS のネイティブ同梱版に関する公開条件も変更していません。

プレリリースを試す場合は [動作レビューの手順](prerelease-review.md)を参照してください。
