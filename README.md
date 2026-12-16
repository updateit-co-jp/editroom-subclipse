# udi-subclipse  [![Build Status](https://github.com/updateit-co-jp/udi-subclipse/actions/workflows/build.yml/badge.svg)](https://github.com/updateit-co-jp/udi-subclipse/actions/workflows/build.yml)

Subclipse をベースにした Eclipse 用の Subversion チームプロバイダーです。

## このフォークの動作要件

- Eclipse の起動に **Java 21 以上**が必要です。ワークスペースの各プロジェクトで設定する Java のバージョンとは別です。
- リリースの下限は **Eclipse Platform 4.36 (2025-06)** です。4.35 でも Java 21 は使用できますが、[Codex for Eclipse](https://github.com/updateit-co-jp/codex-for-eclipse-plugin) と検証基準を揃えるため 4.36 を採用しています。4.35 以前の IDE では先に Eclipse を更新してください。
- この下限は本体とオプションの各 feature に適用します。Graph は GEF、Mylyn 連携は Mylyn 4.7 以降の 4.x 系が必要です。
- 更新サイトだけでは SVN クライアント本体は入りません。JavaHL の同梱と SVNKit への依存解消は別作業です。

## ビルド・導入

JDK 21 に `JAVA_HOME` と `PATH` を合わせ、リポジトリのルートで次を実行します。Maven Wrapper が Maven 3.9.11 を取得します。Tycho は 5.0.3、ビルド対象は Eclipse 2025-06 のリリース時点のリポジトリに固定しています。

```sh
./mvnw -B -ntp clean verify
python3 releng/verify-site.py
```

Windows では `mvnw.cmd` を使用してください。生成した `releng/update-site/target/*.zip` を Eclipse の「ヘルプ」→「新規ソフトウェアのインストール」→「追加」→「アーカイブ」で選択します。

[ビルド用 Maven Wrapper の変更点とライセンス](.mvn/wrapper/README.md)は、配布するプラグインの案内と分けて記載しています。

Linux x86_64 の CI ではさらに `bash releng/verify-platform.sh` を実行します。公式の Eclipse Platform を一時展開し、同じ Java 21 で本体の ZIP を 4.35 で拒否、4.36 で導入できることを p2 director で確認します。既存の Eclipse には触れません。

## 上流プロジェクトの参考情報

以下のリンクは上流 Subclipse 用です。このフォークの配布先・動作要件とは異なります。

## SVNKit

Subclipse has never maintained or been directly involved with [SVNKit](https://svnkit.com), which is provided by TMate Software.

Subclipse is written to Subversion's JavaHL API interface. SVNKit works with Subclipse because it provides an implementation of that interface. We host an Eclipse Marketplace-compatible update site with the SVNKit library out of convenience because SVNKit has never published an update site that works with the Eclipse Marketplace installer. (For those interested in these details, they are providing the old Eclipse 3.0-style update site and not the replacement P2-style site that came with Eclipse 3.2+). The work to republish their site and keep the version up to date and test is more work than we can continue to provide. **The version of the SVNKit library on the site we host is not the latest**.

Newer versions of the SVNKit library are available for download at: https://svnkit.com/download.php. The zipped Eclipse archive is the best way to get the latest version of their library and can be easily installed via the Eclipse install interface by adding the zipped archive or unzipped local update site.

When it is possible, we have always recommended using the native Subversion JavaHL implementation but we recognize this is not always easy to do and using SVNKit is often the simpler path to take.

# このフォークのソースとライセンス

このリポジトリは Update It (updateit-co-jp) が管理する [Subclipse](https://github.com/subclipse/subclipse) のフォークです。
EPL 対象部分のソースは [このフォーク](https://github.com/updateit-co-jp/udi-subclipse) にあり、
ライセンスは [Eclipse Public License 1.0](LICENSE.md) です。同梱する第三者素材にはそれぞれの条件が適用されます。

[配布リリース](https://github.com/updateit-co-jp/udi-subclipse/releases) の更新サイト ZIP に対応するソースは、同じタグの **Source code** から取得できます。
CI の成果物は、作成した Actions 実行のコミットを参照してください。
配布時の確認手順は [対応ソースの案内](docs/release-source.md) にまとめています。
