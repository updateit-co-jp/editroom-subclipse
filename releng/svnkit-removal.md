# SVNKit 撤廃の出荷前検査

[#1](https://github.com/updateit-co-jp/udi-subclipse/issues/1) の検査手順。配布物からの撤廃は、[#2](https://github.com/updateit-co-jp/udi-subclipse/issues/2) の JavaHL 同梱と [#23](https://github.com/updateit-co-jp/udi-subclipse/pull/23) の JavaHL 限定選択とを組み合わせて検証する。

## 更新サイト ZIP

撤廃後のブランチを JDK 21 と新しい依存キャッシュでビルドする。Tycho が旧 SVNKit 更新サイトを参照せずパッケージ生成まで進むことを確認し、次にリポジトリのルートで実行する。

```sh
./mvnw -B -ntp clean verify
python3 releng/verify-svnkit-free.py releng/update-site/target/*.zip
```

検査は p2 の IU、依存、更新サイト参照（`p2.mirrorsURL`・`p2.mirrorsBaseURL` を含む）に加え、feature／バンドルのメタデータと JAR 内のクラス名・入れ子の JAR を調べる。残存箇所を出力して終了コード 1、メタデータの欠落や破損、p2 XML のルートが `repository` 以外の場合は 2。ライセンス通知や説明文での言及だけは依存とみなさない。外部サイトへアクセスせず、既存の Eclipse にも変更を加えない。

この検査の合格は SVNKit が配布物に残っていないことの確認であり、JavaHL が入っていること、JNI がロードできること、p2 のインストールや更新が通ることは保証しない。既存の Java 21／Eclipse 下限検査は別に行う。バンドル構成が変わる際は `releng/verify-site.py` の期待するバンドル・feature 数も見直す。CI では標準 ZIP と、生成した場合は Linux JavaHL 同梱用の ZIP の両方を検査する。

検査コード自体の回帰試験：

```sh
python3 -B releng/tests/test_svnkit_free_site.py
```

## Eclipse の新規導入

対象 OS／アーキテクチャごとに Eclipse の使い捨てコピー、別々の p2 プロファイルとバンドルプール、テスト用ワークスペースと SVN リポジトリを使う。使用する Eclipse／JVM、p2 ZIP の SHA-256、本体の p2 バージョンを記録し、ネットワーク上の別の更新サイトが解決を補っていない状態で確認する。

| ケース | 準備と操作 | 合格条件 |
| --- | --- | --- |
| 新規導入 | SVNKit 未導入の Eclipse 4.36 以降に新 ZIP から本体と対象 OS の JavaHL を入れる。 | 旧更新サイトを設定せずに依存が解決する。JavaHL アダプターと対応 JNI を実際にロードし、チェックアウト・更新・差分・コミットが通る。 |
| JavaHL が使えない | 隔離した試験環境で JavaHL 未導入、または JNI が導入されていない状態をそれぞれ用意する。 | Eclipse の起動とチーム → SVN の設定が利用できる。SVN 操作には JavaHL の導入案内が出て、既存の SVNKit に戻らない。 |

既存作業コピーの形式は暗黙に変更しない。更新の確認には配布 ZIP を使い、手作業で構成した Eclipse での SVN 操作だけを合格としない。資格情報や本番の作業コピーは使用しない。

pre-release（dev 版）からの更新・切り戻しは対象外とする。dev 版は Eclipse から削除し、新しい ZIP で入れ直す。
Linux x86_64 の PR 検証は、新しい Eclipse への新規導入と、JavaHL でのコミット／別作業コピーへの更新を検査する。成功しない場合は出荷候補にしない。
Windows x86_64 と macOS（Apple Silicon・Intel）の候補 CI も、新規導入だけを検査する。
