# editroom-subclipse  [![Build Status](https://github.com/updateit-co-jp/editroom-subclipse/actions/workflows/build.yml/badge.svg)](https://github.com/updateit-co-jp/editroom-subclipse/actions/workflows/build.yml)

Eclipse 用の Subversion チームプロバイダーです。[Subclipse](https://github.com/subclipse/subclipse) から派生し、[update it, Inc.](https://www.updateit.co.jp/) が独自に開発・保守しています。

メンテナーの update it, Inc. は 2006 年から事業を続けています。

## 開発方針

- **上流とは独立して開発します。** GitHub 上の「N commits ahead of subclipse/subclipse:master」や Contribute ボタンは、フォーク関係が登録されているために表示されるものです。上流へ Pull Request を送ることは想定していません。
- **SVN クライアントは JavaHL のみです。** プラグインには SVNKit を同梱せず、JavaHL を読み込めない場合にも SVNKit に切り替えません。
- 不具合報告と要望は、このリポジトリの [Issues](https://github.com/updateit-co-jp/editroom-subclipse/issues) へお寄せください。このフォークの問題を上流の Subclipse へ問い合わせないでください。

## 動作要件

- Eclipse の起動に **Java 21 以上**が必要です。ワークスペースの各プロジェクトで設定する Java のバージョンとは別です。
- 対応する下限は **Eclipse Platform 4.36 (2025-06)** です。4.35 でも Java 21 は使用できますが、[MC-Chappy](https://github.com/updateit-co-jp/editroom-mc-chappy) と検証基準を揃えるため 4.36 を採用しています。4.35 以前の IDE では先に Eclipse を更新してください。
- この下限は本体とオプションの各 feature に適用します。Graph は GEF、Mylyn 連携は Mylyn 4.7 以降の 4.x 系が必要です。
- 本体を選ぶと Graph・Mylyn 連携も導入します。SVNKit のアダプターは含みません。同梱 JavaHL を選ばない場合、SVN 操作には Eclipse 用の JavaHL アダプターと、実行環境に合ったネイティブライブラリが別途必要です。
- 統合更新サイトの同梱 JavaHL は Linux GTK x86_64、Windows x86_64、macOS 15 以上（Apple Silicon / Intel）に対応します。Linux ではAPR、Serf などの共有ライブラリは OS が提供します。同梱版では Eclipse を起動する環境にこれらのライブラリが必要です。

## 構成

| 場所 | 内容 |
| --- | --- |
| `bundles/` | プラグイン本体。`subclipse.core` / `subclipse.ui` / `subclipse.merge` / `subclipse.graph` / `subclipse.mylyn` / `subclipse.doc`、SVN API 層の `svnapi.core`、同梱 JavaHL アダプターの `svnapi.javahl` |
| `features/` | Eclipse feature。`feature.subclipse`(本体)、`feature.graph`、`feature.mylyn` |
| `releng/` | ビルド・検証・配布用の設定。更新サイト、JavaHL、リリース、テスト、検証スクリプトなど |
| `docs/` | ドキュメント([対応ソースの案内](docs/release-source.md)) |

## インストール

[リリース一覧](https://github.com/updateit-co-jp/editroom-subclipse/releases)から安定版（プレリリース表示のない版）の更新サイト ZIP を取得し、Eclipse の「ヘルプ」→「新規ソフトウェアのインストール」→「追加」→「アーカイブ」で選択します。

- 統合更新サイトの `subclipse-<tag>.zip` で「editroom-subclipse」を選ぶと、本体・Revision Graph・Mylyn 連携を導入します。同梱 JavaHL を使う場合は「editroom-subclipse JavaHL (Optional)」を選びます。過去の ZIP では旧表示名の `udi-subclipse` や OS 別の ZIP が使われています。
- 同梱 JavaHL の対応環境は Linux GTK x86_64、Windows x86_64、macOS 15 以上（Apple Silicon / Intel）です。Eclipse と Java は OS・CPU に合った組み合わせを使います。Windows では Microsoft Visual C++ ランタイム（x64）、Linux では APR、Serf などの共有ライブラリが OS 側に必要です。詳細は [JavaHL の案内](releng/javahl/README.md) を参照してください。
- `subclipse-dropins-<tag>.zip` は管理者が Eclipse の `dropins/` に展開する本体用 ZIP です。Graph、Mylyn 連携、SVN クライアントアダプターは収録しません。SVN を使う場合は対応する JavaHL アダプターとネイティブライブラリを別途導入してください。
- ZIP に対応する `.zip.sha256` がある場合は、同じディレクトリに保存し、`sha256sum -c <ファイル名>.zip.sha256` で照合できます。

本家 Subclipse とは別製品です。[Eclipse の製品 ID と導入時の注意](docs/fork-identity.md)を確認してください。プレリリースはアンインストールしてから入れ直す前提で、プレリリース間の更新およびインストール互換性は対象外です。検証用の Eclipse では[動作レビューのチェックリスト](docs/prerelease-review.md)を参照してください。

## SVN 注釈の文字コード

同梱 JavaHL で注釈を開くと、選んだ終了リビジョンの `svn:mime-type` に `charset` 指定があればその文字コードを使います（例：`text/plain; charset=windows-31j`）。指定がない場合、作業コピーを対象にした注釈は Eclipse のファイルのテキスト・エンコード、リポジトリ上のファイルは UTF-8 で読みます。文字コードの指定がない履歴を UTF-8 で読み取れない場合は、読めない箇所だけを置換文字（�）にし、残りのテキストと行ごとの著者・リビジョンを表示します。プロパティまたは作業コピーの設定で指定された文字コードと内容が一致しない場合はエラーを示します。注釈表示はリポジトリの内容やプロパティを変更しません。

## ビルド

JDK 21 に `JAVA_HOME` と `PATH` を合わせ、リポジトリのルートで次を実行します。Maven Wrapper が Maven 3.9.11 を取得します。Tycho は 5.0.3、ビルド対象は Eclipse 2025-06 のリリース時点のリポジトリに固定しています。

```sh
./mvnw -B -ntp clean verify
python3 releng/verify-site.py
```

- Windows では `mvnw.cmd` を使用してください。
- 生成物は `releng/update-site/target/*.zip` です。
- タグを切る前の非公開ビルドと、タグ付きビルドの出荷条件は[リリース前の検証手順](docs/release-validation.md)を参照してください。
- [ビルド用 Maven Wrapper の変更点とライセンス](.mvn/wrapper/README.md)は、配布するプラグインの案内と分けて記載しています。
- Linux x86_64 の CI ではさらに `bash releng/verify-platform.sh` を実行します。公式の Eclipse Platform を一時展開し、同じ Java 21 で本体の ZIP を 4.35 で拒否、4.36 で導入できることを p2 director で確認します。既存の Eclipse には触れません。

## ソースとライセンス

このリポジトリは [update it, Inc.](https://www.updateit.co.jp/) が運営しています。EPL 対象部分のソースはこのリポジトリにあり、ライセンスは [Eclipse Public License 1.0](LICENSE.md) です。同梱する第三者素材にはそれぞれの条件が適用されます。ソースファイルの著作権表示の付け方は[ライセンスヘッダーの規則](docs/license-headers.md)に従い、`releng/license-headers.py` で検査します。

[配布リリース](https://github.com/updateit-co-jp/editroom-subclipse/releases) の更新サイト ZIP に対応するソースは、同じタグの **Source code** から取得できます。CI の成果物は、作成した Actions 実行のコミットを参照してください。配布時の確認手順は [対応ソースの案内](docs/release-source.md) にまとめています。

## EDITROOM シリーズ

update it, Inc. がメンテナンスする OSS です。

- **editroom-subclipse**（このリポジトリ）: Eclipse 用の Subversion プラグイン — [公式ページ](https://updateit-co-jp.github.io/editroom-subclipse/)
- [MC-Chappy](https://github.com/updateit-co-jp/editroom-mc-chappy): Eclipse から OpenAI Codex を使うプラグイン — [公式ページ](https://updateit-co-jp.github.io/editroom-mc-chappy/)
- [trac moon](https://github.com/updateit-co-jp/editroom-tracmoon): Trac をもとにしたプロジェクト管理ツール — [公式ページ](https://updateit-co-jp.github.io/editroom-tracmoon/)

## 上流について

このプロジェクトは [Subclipse](https://github.com/subclipse/subclipse) をもとにしています。上流の Eclipse Marketplace 向け更新サイトや SVNKit の配布案内は、このフォークの配布先・動作要件とは無関係です。
