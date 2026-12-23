# editroom-subclipse 開発ルール

## EDITROOMシリーズとJavaパッケージ名

EDITROOMは、update it, Inc. がメンテナンスする独自フォークOSSなどのグループ名・共通接頭辞。editroom-subclipse、MC-Chappy、Trac Moonを含む。Python製のTrac Moonには以下のJava規則を適用しない。

新規の自社Javaパッケージには `jp.updateit.editroom.subclipse` またはそのサブパッケージを使う。EDITROOMシリーズのJava命名規則は `jp.updateit.editroom.<製品・機能>` とする。

この規則は新しく定義するパッケージが対象。既存の `jp.updateit.subclipse.*` や、上流から引き継いだ `com.collabnet.*`・`org.tigris.*` のコードを一括改名せず、既存パッケージ内の保守は継続できる。上流由来のコードを追加する際は、Javaパッケージと合わせて必要な著作権表示・互換性を個別にレビューする。既存のOSGi/feature/p2 ID、Eclipse拡張ID、設定キー、保存場所はJavaパッケージとは別の契約であり、このルールで変更しない。

PRでは、マージ先の基準コミットに存在しないパッケージを検査する。ローカルでは新規ファイルを `git add` した上で、次を実行する（`<base>` は対象ブランチまたはコミット）。

```sh
python3 -B releng/check-java-packages.py --base <base>
python3 -B releng/tests/test_java_packages.py
```
