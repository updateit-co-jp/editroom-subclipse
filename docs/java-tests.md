# Java の回帰試験

ブランチへの push は従来どおり短い smoke 試験です。マージ後とリリース検証の Linux ジョブでは、実際に統合更新サイトからインストールした Eclipse の JAR を使い、`releng/tests` 以下の単体 Java 試験を実行します。並列ジョブや新しいキューは追加しません。

JDK 21 と、対象コミットの統合更新サイトから本体を導入した Linux 版 Eclipse を用意し、次を実行します。試験はこのスクリプトのあるチェックアウトのルートを作業場所にします。

```sh
python3 -B releng/tests/run-java-tests.py /path/to/eclipse/plugins
```

新しい単体試験は `releng/tests` に `public static void main(String[] args)` を持つ Java ファイルとして追加してください。全件をコンパイルし、別々の JVM で実行します。コンパイルエラー、失敗、時間切れは CI の失敗になります。

## 別の起動方法が必要な6件

以下は単体ランナーの成功件数に含めません。手動項目は配布用ではなく、テスト専用の Eclipse／ワークスペースと作業コピーで試してください。

| ファイル | 理由と確認方法 |
| --- | --- |
| CoreStartupTest | Equinox の IApplication。Linux で `bash releng/verify-platform.sh` が使い捨て Eclipse に導入し実行します。 |
| ConfigureTagsRevisionTest | テスト用 UI バンドルで、作業コピーの `subclipse:tags` に同クラスの `FIXTURE` を設定し、UI スレッドから `verify(shell, target)` を呼びます。 |
| HistoryChangePathSelectionTest | テスト用 UI バンドルで History の変更パス表示とオンデマンド取得を有効にし、異なる2行を `verify(page, first, last)` に渡します。表・ツリー・フラットで繰り返します。 |
| MylynRepositoryMatchTest | テスト用 Mylyn バンドルから `verify()` を呼びます。稼働中の Mylyn API が必要ですが、外部のチケットシステムは不要です。 |
| MylynTaskReferenceTest | Mylyn を導入したテスト環境でローカルとリポジトリの履歴を開き、同クラスの Javadoc にある `bugtraq:*` の設定・行を使い `verifyPair` などを呼びます。 |
| SvnPropertiesWindowTest | テスト用 UI バンドルで Workbench の UI スレッドから `run(firstWindow)` を呼び、複数ウィンドウの SVN プロパティビューを確認します。 |
