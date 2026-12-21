# 独立した ID の版を Eclipse に導入する

Eclipse の p2 では、本家 Subclipse と dev4 までの udi-subclipse の本体 ID は `org.tigris.subversion.subclipse.feature.group` です。この変更後の本体は `jp.updateit.subclipse.feature.group` で、別製品として扱われます。従来の導入を「更新の確認」で自動置換しません。Linux JavaHL 同梱を選ぶ場合も、旧 feature とは別の `jp.updateit.subclipse.javahl.linux.integration.feature.group` を使います。JavaHL の実装とネイティブフラグメントの ID は変更していません。

最初は、既存の Eclipse、ワークスペース、作業コピーとは別に検証環境を用意し、「ヘルプ → 新規ソフトウェアのインストール」で **udi-subclipse** を明示的に導入してください。同じ Eclipse に本家・旧版と混在させて使うことは、共有アダプターやネイティブライブラリの解決、Team メニューの挙動が異なるため、この変更の対応範囲外です。旧版から新しい版に移行する場合は、上書きや混在ではなく、別の Eclipse で先に確認してください。

旧 Eclipse のプロジェクトの Team 紐付け、リポジトリー登録、保存した資格情報、設定、パースペクティブは新しい ID に自動移行しません。新しい Eclipse で接続先と設定を登録し、作業コピーはバックアップで編集を保全したうえで、新しいワークスペースに取り込み、必要なら Team の共有を設定します。旧ワークスペースの `.metadata` や作業コピーの `.svn` を削除する必要はありません。従来の版に戻る場合は、元の Eclipse とワークスペースを使ってください。

Java のソースパッケージ、クライアントアダプター API、Subversion のリポジトリーや作業コピーの形式は、この ID 変更に含みません。Windows/macOS のネイティブ同梱版に関する公開条件も変更していません。
