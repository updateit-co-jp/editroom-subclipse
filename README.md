# udi-subclipse  [![Build Status](https://github.com/updateit-co-jp/udi-subclipse/actions/workflows/build.yml/badge.svg)](https://github.com/updateit-co-jp/udi-subclipse/actions/workflows/build.yml)

Eclipse 用の Subversion チームプロバイダーです。[Subclipse](https://github.com/subclipse/subclipse) から派生し、[update it, Inc.](https://www.updateit.co.jp/) が独自に開発・保守しています。

## 開発方針

- **上流とは独立して開発します。** GitHub 上の「N commits ahead of subclipse/subclipse:master」や Contribute ボタンは、フォーク関係が登録されているために表示されるものです。上流へ Pull Request を送ることは想定していません。
- **SVN クライアントは JavaHL を直接使う方針です。** SVNKit への依存は段階的に取り除きます。
- 不具合報告と要望は、このリポジトリの [Issues](https://github.com/updateit-co-jp/udi-subclipse/issues) へお寄せください。このフォークの問題を上流の Subclipse へ問い合わせないでください。

## 動作要件

- Eclipse の起動に **Java 21 以上**が必要です。ワークスペースの各プロジェクトで設定する Java のバージョンとは別です。
- 対応する下限は **Eclipse Platform 4.36 (2025-06)** です。4.35 でも Java 21 は使用できますが、[Codex for Eclipse](https://github.com/updateit-co-jp/codex-for-eclipse-plugin) と検証基準を揃えるため 4.36 を採用しています。4.35 以前の IDE では先に Eclipse を更新してください。
- この下限は本体とオプションの各 feature に適用します。Graph は GEF、Mylyn 連携は Mylyn 4.7 以降の 4.x 系が必要です。
- SVN 操作にはクライアントが必要です。オフライン版には SVNKit を同梱します。OS 別の JavaHL 同梱は [Issue #2](https://github.com/updateit-co-jp/udi-subclipse/issues/2) で扱います。

## 構成

| 場所 | 内容 |
| --- | --- |
| `bundles/` | プラグイン本体。`subclipse.core` / `subclipse.ui` / `subclipse.merge` / `subclipse.graph` / `subclipse.mylyn` / `subclipse.doc`、SVN API 層の `svnapi.core` / `svnapi.svnkit` |
| `features/` | Eclipse feature。`feature.subclipse`(本体)、`feature.graph`、`feature.mylyn`、`feature.svnkit` |
| `releng/` | ビルド・検証・配布用の設定。更新サイト、JavaHL、リリース、テスト、検証スクリプトなど |
| `docs/` | ドキュメント([対応ソースの案内](docs/release-source.md)) |

## インストール

[リリース](https://github.com/updateit-co-jp/udi-subclipse/releases)から、導入方法に合った ZIP を一つ取得します。

| ZIP | 収録内容と導入方法 |
| --- | --- |
| `subclipse-update-site-<tag>.zip` | 本体とオプションの feature。Eclipse の「ヘルプ」→「新規ソフトウェアのインストール」→「追加」→「アーカイブ」で指定し、必要な feature を選びます。依存が足りない場合は対応する更新サイトが必要です。 |
| `subclipse-dropins-<tag>.zip` | 本体のみ。Eclipse を終了し、ZIP 直下の `subclipse/` を Eclipse の `dropins/` に展開して再起動します。macOS の Eclipse.app では `Contents/Eclipse/dropins/` を使います。SVN 操作に使うクライアントは別途用意してください。 |
| `subclipse-offline-svnkit-<tag>.zip` | 本体と SVNKit、SQLJet、Trilead SSH。Eclipse 4.36 以降の「アーカイブ」で指定し、「udi-subclipse (offline with SVNKit)」カテゴリの本体と SVNKit Client Adapter を選びます。他の更新サイトに接続して依存関係を探すチェックは外せます。 |

各 ZIP と同じ名前の `.sha256` でダウンロードを検証できます。従来の `subclipse-<tag>.zip` も更新サイトとしてインストールできます。

## ビルド

JDK 21 に `JAVA_HOME` と `PATH` を合わせ、リポジトリのルートで次を実行します。Maven Wrapper が Maven 3.9.11 を取得します。Tycho は 5.0.3、ビルド対象は Eclipse 2025-06 のリリース時点のリポジトリに固定しています。

```sh
./mvnw -B -ntp clean verify
python3 releng/verify-site.py
python3 releng/package-release.py local release-assets
```

- Windows では `mvnw.cmd` を使用してください。
- Maven が更新サイトとオフライン版の p2 リポジトリを生成し、梱包スクリプトが配布 ZIP とチェックサムを指定先に出力します。
- [ビルド用 Maven Wrapper の変更点とライセンス](.mvn/wrapper/README.md)は、配布するプラグインの案内と分けて記載しています。
- Linux x86_64 の CI ではさらに `bash releng/verify-platform.sh release-assets` を実行します。一時展開した公式 Eclipse Platform で、更新サイトの互換性、dropins での本体起動、オフライン版での SVN リポジトリ作成を確認します。

## ソースとライセンス

このリポジトリは [update it, Inc.](https://www.updateit.co.jp/) が運営しています。EPL 対象部分のソースはこのリポジトリにあり、ライセンスは [Eclipse Public License 1.0](LICENSE.md) です。同梱する第三者素材にはそれぞれの条件が適用されます。

[配布リリース](https://github.com/updateit-co-jp/udi-subclipse/releases) の各 ZIP に対応するソースは、同じタグの **Source code** から取得できます。CI の成果物は、作成した Actions 実行のコミットを参照してください。配布時の確認手順は [対応ソースの案内](docs/release-source.md) にまとめています。

## 上流について

このプロジェクトは [Subclipse](https://github.com/subclipse/subclipse) をもとにしています。上流の Eclipse Marketplace 向け更新サイトや SVNKit の配布案内は、このフォークの配布先・動作要件とは無関係です。
