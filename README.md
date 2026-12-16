# udi-subclipse  [![Build Status](https://github.com/updateit-co-jp/udi-subclipse/actions/workflows/build.yml/badge.svg)](https://github.com/updateit-co-jp/udi-subclipse/actions/workflows/build.yml)

Subclipse をベースにした Eclipse 用の Subversion チームプロバイダーです。

## このフォークの動作要件

- Eclipse の起動に **Java 21 以上**が必要です。ワークスペースの各プロジェクトで設定する Java のバージョンとは別です。
- リリースの下限は **Eclipse Platform 4.36 (2025-06)** です。4.35 でも Java 21 は使用できますが、[Codex for Eclipse](https://github.com/updateit-co-jp/codex-for-eclipse-plugin) と検証基準を揃えるため 4.36 を採用しています。4.35 以前の IDE では先に Eclipse を更新してください。
- この下限は本体とオプションの各 feature に適用します。Graph は GEF、Mylyn 連携は Mylyn 4.7 以降の 4.x 系が必要です。
- 標準の更新サイトに含まれるのは本体・Graph・Mylyn 連携です。SVNKit のアダプターは含みません。SVN 操作には Eclipse 用の JavaHL アダプターと、実行環境に合ったネイティブライブラリが別途必要です。

## ビルド・導入

JDK 21 に `JAVA_HOME` と `PATH` を合わせ、リポジトリのルートで次を実行します。Maven Wrapper が Maven 3.9.11 を取得します。Tycho は 5.0.3、ビルド対象は Eclipse 2025-06 のリリース時点のリポジトリに固定しています。

```sh
./mvnw -B -ntp clean verify
python3 releng/verify-site.py
```

Windows では `mvnw.cmd` を使用してください。生成した `releng/update-site/target/*.zip` を Eclipse の「ヘルプ」→「新規ソフトウェアのインストール」→「追加」→「アーカイブ」で選択します。

Linux x86_64 の CI ではさらに `bash releng/verify-platform.sh` を実行します。公式の Eclipse Platform を一時展開し、同じ Java 21 で本体の ZIP を 4.35 で拒否、4.36 で導入できることを p2 director で確認します。既存の Eclipse には触れません。

### JavaHL の導入

Linux x86_64 では、[JavaHL 同梱候補の準備手順](releng/javahl/README.md) に従い、専用の更新サイトを別途ビルドできます。標準 ZIP に JNI は入っていません。対象 OS での JavaHL 導入と SVN 操作を確認するまでは、標準 ZIP を単独のリリースとして配布しないでください。

この更新サイトは、旧環境に別途インストールされた SVNKit を自動で削除しません。既存の Eclipse を更新する場合は、必要な JavaHL が利用できることを先に確認してください。

# このフォークのソースとライセンス

このリポジトリは Update It (updateit-co-jp) が管理する [Subclipse](https://github.com/subclipse/subclipse) のフォークです。
EPL 対象部分のソースは [このフォーク](https://github.com/updateit-co-jp/udi-subclipse) にあり、
ライセンスは [Eclipse Public License 1.0](LICENSE.md) です。同梱する第三者素材にはそれぞれの条件が適用されます。

[配布リリース](https://github.com/updateit-co-jp/udi-subclipse/releases) の更新サイト ZIP に対応するソースは、同じタグの **Source code** から取得できます。
CI の成果物は、作成した Actions 実行のコミットを参照してください。
配布時の確認手順は [対応ソースの案内](docs/release-source.md) にまとめています。
