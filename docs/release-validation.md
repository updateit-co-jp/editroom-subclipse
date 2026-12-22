# 配布物のビルドと検証

現在の開発プレリリースは、統合 p2 と管理者向け Dropins の2種類を配布します。統合 p2 は Linux GTK x86_64、Windows x86_64、macOS（Apple Silicon／Intel）の JavaHL に対応します。Windows/macOS の評価版は製品の署名・公証を必須としません。固定した公式 JavaHL 入力、ハッシュ、依存関係、ライセンスと通知の検証は署名の有無にかかわらず行います。

## タグを切る前

「Subclipse Build」の「Run workflow」でブランチを選び、既存タグ欄 `tag` は空欄にします。全同梱版を確認する場合は `preview_tag` に予定のプレリリースタグを指定します。タグや Release を作成・更新せず、Actions の成果物だけを作ります。

現在の開発プレリリースにテスト免除はありません。旧 `v5.0.0-dev1`〜`v5.0.0-dev10` の Git タグは履歴として残しますが、このワークフローで再ビルドして Release を再作成する対象ではありません。

開発プレリリース（`-dev001`〜`-dev999` で終わるタグ）は、リリースのビルドと実機テストを別の Actions として動かします。「Subclipse Build」はビルドと配布物の検査が終わりしだい Release の下書きを作り、同じ出荷 ZIP の実機テストを「Subclipse Release Runtime」として起動します。下書きはテストの完了も合否も待ちません。公開前に、同じコミットと統合 ZIP で Linux x86_64、Windows x86_64、macOS Apple Silicon／Intel の4環境すべてに合格したことを確認してください。`preview_tag` に dev のタグを指定したリハーサルも同じ分け方です。

RC などそれ以外のプレリリースは、同じコミットおよび同じ出荷 ZIP で、Linux x86_64、Windows x86_64、macOS の Apple Silicon と Intel の新規導入と JavaHL の基本動作の試験を通す必要があります。プレリリース間の更新や移行は対象外です。

## ブランチとマージ後のテスト

- 通常の作業ブランチへの push は「Subclipse Branch Smoke」を実行します。作業ブランチにすでに PR があっても push 側だけで実行します。外部 fork の場合は受け入れ側リポジトリの PR 側で実行します。同じブランチ／外部 PR で新しい変更が来たら古いスモークテストを中止します。
- スモークテストは Linux 1 ジョブ（上限5分）で、パッチの文字コード処理、Revision Graph のファイル名、p2 の選択肢と SVNKit 非同梱の検査ロジック、リリース分岐を確認します。Eclipse のダウンロード・起動、JavaHL ネイティブ検査、Maven ビルドはこのジョブに含めません。PR のビルド・配布 ZIP の検査と CodeQL の検査・週次実行は従来どおりです。
- `master` に反映されたコミットは「Subclipse Post-merge Runtime」で Linux x86_64、Windows x86_64、macOS Apple Silicon／Intel の実 Eclipse を使って検証します。動作中の1回は中断せず、待機枠は1件だけです。後から来た実行が待機中の実行を置き換えます。押し出された実行は GitHub 上で **Cancelled** と表示され、テストは行われません。手動で古い実行を再試行する場合も、同じ待機枠を使う点に注意してください。
- タグによるリリース、または上記の `preview_tag` による明示的なリハーサルは、この待機枠とは独立しています。開発プレリリース以外では、同じコミットの配布物に対する既定の検証に合格するまで下書きを作りません。マージ後の結果を流用しません。

## Eclipse のバージョン

タグの数値部分はリポジトリの製品バージョンと一致させます。開発版の番号は3桁のゼロ埋めとし、`v5.0.0-dev011` の本体・Graph/Mylyn・Merge・同梱版の導入用 feature は `5.0.0.dev011` にそろえます。Eclipse p2 は qualifier を文字列で比較するため、`dev009` < `dev010` < `dev011`、`dev099` < `dev100` にそろいます。`dev000`、桁不足、4桁以上は受け付けません。安定版 `v5.0.0` はタイムスタンプや空の qualifier を使わず `5.0.0.release` とします。その他のプレリリースは従来どおりタグの接尾辞を使い、ドットをアンダースコアに置き換えます。

旧形式の `dev8` や `dev10` は、文字列比較では `dev011` より新しい扱いです。旧形式が入っている Eclipse では、本体と JavaHL の任意項目をアンインストールして再起動し、新形式を新規導入してください。ワークスペースの削除は不要です。新形式でもプレリリース間の更新・移行は保証せず、入れ直す運用です。

JavaHL 自体は Apache Subversion 1.15.0 のままです。Eclipse の JavaHL アダプターとフラグメントは `1.15.0.dev011` のような Eclipse 上の版を表示しますが、同梱する JavaHL API・ネイティブの版を変更するものではありません。外部 clientadapter のバージョン系列も変えません。

## タグを切った後

タグに対応するコミットと検証済みの ZIP・SHA-256 が一致することを確認し、すべての条件を満たしたときだけ GitHub Release の下書きに添付します。Actions は公開や、既に公開したファイルの差し替えを行いません。

安定版も Actions 内では署名せず、未署名のビルド成果物を下書きで引き渡します。既存の安定版の下書きがある場合は、CI は署名済みファイルを保護するため上書きしません。必要な署名は担当者がファイル単位で行い、必要に応じて再梱包し、変更後のファイルで SHA-256 を更新・再検証してから手動で公開します。署名で p2 内の JAR の内容が変わる場合は、p2 のアーティファクトメタデータ（チェックサム、サイズ）と最終 ZIP の SHA-256 を更新し、配布する最終 ZIP を使って Eclipse への新規インストールを確認します。安定版の Windows/macOS 配布・第三者再配布の承認は、評価版から引き継ぎません。

## 共通の p2 更新サイトの検証

共通 p2 の「Subclipse」カテゴリには `udi-subclipse` と `udi-subclipse JavaHL (Optional)` の2項目を表示します。Eclipse の「Group items by category」のオン／オフにかかわらず、依存関係として使う内部 feature は選択肢に表示しません。初期状態ではどちらにもチェックが入っていません。本体を選ぶと Revision Graph と Mylyn 連携も導入します。JavaHL を選ぶだけでも本体が入り、「すべて選択」でも、Linux GTK x86_64、Windows x86_64、macOS Cocoa Apple Silicon／Intel のうち、その Eclipse に合う JavaHL だけを導入します。対象外の OS／CPU では JavaHL の項目を選んでも同梱ライブラリは入りません。その環境で SVN を使う場合は、互換性のある外部 JavaHL が別途必要です。macOS の同梱版は Sequoia 15 以上が対象です。

Graph／Mylyn の依存バンドルは同梱せず、未導入の場合は p2 がリポジトリ記載の Eclipse 公式依存元から取得します。Eclipse では「Contact all update sites during install to find required software」を有効にします。アーカイブ ZIP からのインストールでも、依存バンドルが入っていなければ通信が必要です。すでに入っている環境ではアーカイブをオフラインで使えます。従来の管理者向け Dropins は本体のみのままです。

検証用の Actions は公開権限を持たず、4 環境すべてで同一ハッシュの候補 ZIP を新規導入します。プラットフォーム別の既存 ZIP を連結すると、同じ p2 識別子・版で異なる JAR が混在するため使いません。単一ビルドでは公式 Linux 入力の JavaHL API JAR を 1 個だけ載せ、Windows/macOS のネイティブファイルは元のまま使用します。開発プレリリースではビルドと配布物の検査に合格した場合に、それ以外のプレリリースでは同一 ZIP が4環境すべてに合格した場合だけ、共通 p2 の `subclipse-<tag>.zip` と管理者向け Dropins を GitHub Release の下書きに添付します。両 ZIP に SHA-256 を付けます。安定版での Windows/macOS 配布承認と人手署名は別です。

利用者が Eclipse に登録する評価版URLは `https://updateit-co-jp.github.io/udi-subclipse/updates/preview/` の1本とし、公開時にその先を検証済みの版固定リポジトリに切り替えます。評価版と安定版の URL は共用しません。評価版同士の自動更新や設定移行は保証せず、新しい評価版を試すときは先に旧版をアンインストールして Eclipse を再起動します。今回の PR は、タグを作らず、既存の更新サイト・リリース・アーカイブも変更しません。
