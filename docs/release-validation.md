# 配布物のビルドと検証

安定版とプレリリースは、統合 p2 と管理者向け Dropins の2種類を配布します。統合 p2 は Linux GTK x86_64、Windows x86_64、macOS（Apple Silicon／Intel）の JavaHL に対応します。安定版・プレリリースともに製品の JAR 署名は不要です。固定した公式 JavaHL 入力、ハッシュ、依存関係、ライセンスと通知は署名とは別に検証します。

## タグを切る前

「Subclipse Build」の「Run workflow」でブランチを選び、既存タグ欄 `tag` は空欄にします。統合配布のリハーサルには `preview_tag` に予定のタグ名を指定します。安定版を検証するときは`v5.0.0.release` などを指定します。これはタグや Release を作成・更新せず、Actions の成果物とテスト結果だけを作ります。

旧 `v5.0.0-dev1`〜`v5.0.0-dev10` の Git タグと既存の公開物は変更しません。旧形式のタグは、現在のリリースワークフローで新たにビルド・公開する対象ではありません。

開発プレリリース（`-dev001`〜`-dev999` で終わるタグ）は、「Subclipse Build」でビルドと配布物の検査を行い、Release の下書きを作ります。同じコミットと出荷 ZIP の実機テストは「Subclipse Release Runtime」で別に実行します。`preview_tag` に開発版のタグを指定したリハーサルも同じ分け方です。

安定版と RC など開発版以外のプレリリースは、同じコミットおよび同じ統合 ZIP で、Linux x86_64、Windows x86_64、macOS の Apple Silicon と Intel の新規導入と JavaHL の基本動作の試験を通す必要があります。プレリリース間の更新や移行は対象外です。ランナー未割り当てや実行中は成功ではありません。

## ブランチとマージ後のテスト

- 通常の作業ブランチへの push は「Subclipse Branch Smoke」を実行します。作業ブランチにすでに PR があっても push 側だけで実行します。外部 fork の場合は受け入れ側リポジトリの PR 側で実行します。同じブランチ／外部 PR で新しい変更が来たら古いスモークテストを中止します。
- スモークテストは Linux 1 ジョブ（上限5分）で、パッチの文字コード処理、Revision Graph のファイル名、p2 の選択肢と SVNKit 非同梱の検査ロジック、リリース分岐を確認します。Eclipse のダウンロード・起動、JavaHL ネイティブ検査、Maven ビルドはこのジョブに含めません。PR のビルド・配布 ZIP の検査と CodeQL の検査・週次実行は従来どおりです。
- `master` に反映されたコミットは「Subclipse Post-merge Runtime」で Linux x86_64、Windows x86_64、macOS Apple Silicon／Intel の実 Eclipse を使って検証します。動作中の1回は中断せず、待機枠は1件だけです。後から来た実行が待機中の実行を置き換えます。押し出された実行は GitHub 上で **Cancelled** と表示され、テストは行われません。手動で古い実行を再試行する場合も、同じ待機枠を使う点に注意してください。
- タグによるリリース、または上記の `preview_tag` による明示的なリハーサルは、この待機枠とは独立しています。開発プレリリース以外では、同じコミットの配布物に対する既定の検証に合格するまで下書きを作りません。マージ後の結果を流用しません。

## Eclipse のバージョン

タグの数値部分はリポジトリの製品バージョンと一致させます。開発版の番号は3桁のゼロ埋めとし、`v5.0.0-dev901` の本体・Graph/Mylyn・Merge・同梱版の導入用 feature は `5.0.0.dev901` にそろえます。Eclipse p2 は qualifier を文字列で比較するため、`dev009` < `dev010` < `dev011`、`dev099` < `dev100` にそろいます。`dev000`、桁不足、4桁以上は受け付けません。安定版 `v5.0.0.release` はタイムスタンプや空の qualifier を使わず `5.0.0.release` とします。その他のプレリリースは従来どおりタグの接尾辞を使い、ドットをアンダースコアに置き換えます。

初回の新形式は `dev901` です。文字列比較では `dev901` は旧形式の `dev8` や `dev10` より新しく、以後は `dev902` 以降へ進めれば版番号順を維持できます。`dev011` のように小さい番号へ戻すと、Eclipse は旧版と判断します。版番号の順序と、実際の導入や設定の引き継ぎは別です。上書きできない場合は、本体と JavaHL の任意項目をアンインストールし、Eclipse を再起動して新規導入してください。ワークスペースの削除は不要です。

JavaHL 自体は Apache Subversion 1.15.0 のままです。Eclipse の JavaHL アダプターとフラグメントは `1.15.0.dev901` のような Eclipse 上の版を表示しますが、同梱する JavaHL API・ネイティブの版を変更するものではありません。外部 clientadapter のバージョン系列も変えません。

## タグを切った後

タグに対応するコミットと検証済みの ZIP・SHA-256 が一致することを確認し、すべての条件を満たしたときだけ GitHub Release の下書きに添付します。Actions は公開や、既に公開したファイルの差し替えを行いません。

### 開発プレリリースの手動公開

1. タグのコミット、ビルド成功、配布物検査の成功を確認します。統合 p2 と Dropins の ZIP・SHA-256 が検証済みの成果物と一致することを確認してください。ビルドや配布物検査の失敗は、下書きがあっても公開できる理由にはなりません。
2. 同じコミットと統合 ZIP を使う別の実機テストの最新結果を確認します。**ランナーの割り当て待ちを理由に公開を止める必要はありません。** 別の実機テストは中止せず、完了を公開の必須条件にしません。実行済みのテストで製品の不具合を確認した場合、または失敗原因をまだ切り分けられない場合は、公開を保留します。ランナー未割り当てでテストが始まらなかったことと、実行して失敗したことは区別します。
3. リリースノートに、確認済みの OS／CPU と、割り当て待ち・実行中・未実施など結果が出ていない環境を分けて記載し、該当するビルドとテストの実行リンクを添えます。同梱していることを動作確認済みとは書きません。担当者がプレリリースとして手動で公開してください。その後の実機テストで不具合が見つかった場合は、記録して別途対応を判断します。

上記の実機テスト待ちの扱いは開発プレリリースだけに適用します。RC と安定版では、引き続き4環境すべてで同じ ZIP の実機検証が必要です。

### 安定版の下書きと公開前の確認

1. `vX.Y.Z.release` 形式の正式タグに対応するコミットの統合 p2 ZIP を、Linux、Windows、macOS Apple Silicon／Intel の4環境で検証します。同じコミットと同じ ZIP の全実行が成功した場合だけ、次に進みます。Linux 専用の ZIP やマージ後のテスト結果は代用しません。
2. 統合 p2 は、[`udi-javahl` の公開ビルド](https://github.com/updateit-co-jp/udi-javahl/releases)を `releng/javahl/javahl-release.properties` のタグと OS／CPU ごとの SHA-256 で固定します。ビルドで元 ZIP と同梱内容のハッシュ、ネイティブ依存、各フラグメントに収録された `LICENSE`、`NOTICE`、`PROVENANCE.md` を確認します。JavaHL（Apache Subversion）は [Apache License 2.0 §2・§4](https://www.apache.org/licenses/LICENSE-2.0) の条件に従い再配布できます。同梱する依存ライブラリにはそれぞれのライセンスが適用されます。元の入力を更新する PR では、来歴、追加・変更されたライブラリ、ライセンスと表示する通知も確認してください。個別の許諾を要する入力は、許諾を確認できるまで収録しません。別の Issue コメントに承認を書いて、その URL を CI に記入する作業は不要です。
3. Actions は署名や公開をせず、検証済みの統合 p2 と Dropins と各 SHA-256 を GitHub Release の下書きとして引き渡します。既存の安定版の下書きは上書きしません。製品の JAR 署名を公開の前提とはしません。OS 向けネイティブ署名などは、この JAR 署名とは別です。
4. 担当者が下書きで、タグと検証済みコミット、ZIP と各 SHA-256、4環境の結果、同梱ライセンスと通知、リリースノートを確認します。`python3 -B releng/verify-release-version.py subclipse-v5.0.0.release.zip 5.0.0.release unified` と `python3 -B releng/javahl/verify_unified_preview.py subclipse-v5.0.0.release.zip` を公開予定のファイルに対して実行できます。通常は検証済み ZIP を変更せず、担当者が手動で公開します。
5. 例外的に何らかの理由で ZIP や内包するファイルを変更する場合は、対応する最終 ZIP の SHA-256 を更新します。p2 内の JAR を変更した場合は p2 のアーティファクトメタデータのサイズとチェックサムを再生成し、`artifacts.jar` と、配布する場合は `artifacts.xml`／`artifacts.xml.xz` を一致させます。フラグメント内のネイティブファイルを変更する場合は元配布物の来歴・ハッシュを保持し、`native/SHA256SUMS` を最終実体に揃えます。変更した配布物は同じ検証に加えて対応環境で導入・動作確認をやり直し、変更前の結果を代用しません。

## 共通の p2 更新サイトの検証

共通 p2 の「Subclipse」カテゴリには `editroom-subclipse` と `editroom-subclipse JavaHL (Optional)` の2項目を表示します。Eclipse の「Group items by category」のオン／オフにかかわらず、依存関係として使う内部 feature は選択肢に表示しません。初期状態ではどちらにもチェックが入っていません。本体を選ぶと Revision Graph と Mylyn 連携も導入します。JavaHL を選ぶだけでも本体が入り、「すべて選択」でも、Linux GTK x86_64、Windows x86_64、macOS Cocoa Apple Silicon／Intel のうち、その Eclipse に合う JavaHL だけを導入します。対象外の OS／CPU では JavaHL の項目を選んでも同梱ライブラリは入りません。その環境で SVN を使う場合は、互換性のある外部 JavaHL が別途必要です。macOS の同梱版は Sequoia 15 以上が対象です。

Graph／Mylyn の依存バンドルは同梱せず、未導入の場合は p2 がリポジトリ記載の Eclipse 公式依存元から取得します。Eclipse では「Contact all update sites during install to find required software」を有効にします。アーカイブ ZIP からのインストールでも、依存バンドルが入っていなければ通信が必要です。すでに入っている環境ではアーカイブをオフラインで使えます。従来の管理者向け Dropins は本体のみのままです。

検証用の Actions は公開権限を持たず、4 環境すべてで同一ハッシュの候補 ZIP を新規導入します。プラットフォーム別の既存 ZIP を連結すると、同じ p2 識別子・版で異なる JAR が混在するため使いません。単一ビルドでは公式 Linux 入力の JavaHL API JAR を 1 個だけ載せ、Windows/macOS のネイティブファイルは元のまま使用します。開発プレリリースではビルドと配布物の検査、RC では同じ ZIP に対する4環境の実機試験、安定版では実機試験と同梱物の検証を行い、公開前に担当者が下書きを確認します。GitHub Release の下書きには共通 p2 の `subclipse-<tag>.zip` と管理者向け Dropins を添付し、両 ZIP に SHA-256 を付けます。

利用者が Eclipse に登録する評価版 URL は `https://updateit-co-jp.github.io/editroom-subclipse/updates/preview/` の1本です。安定版は別の `https://updateit-co-jp.github.io/editroom-subclipse/updates/stable/` の1本を予定し、担当者が公開した ZIP を匿名 HTTPS で取得・照合できる状態にしてから、その版固定リポジトリへ向けます。評価版を混ぜたり、未公開の下書きや Actions の一時 URL を参照したりしません。評価版同士の自動更新や設定移行は保証せず、新しい評価版を試すときは先に旧版をアンインストールして Eclipse を再起動します。今回の PR は、タグを作らず、既存の更新サイト・リリース・アーカイブも変更しません。
