# ビルド用の Apache Maven Wrapper

このリポジトリは [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/) 3.3.4 の `only-script` を使用します。
ソースに含めるのは起動スクリプトと設定で、Wrapper の JAR や Maven 本体は含めません。
プラグインの更新サイトには、これらのビルド用ファイルを同梱しません。

- [`mvnw`](../../mvnw)：[12cff8b9](https://github.com/updateit-co-jp/udi-subclipse/commit/12cff8b9c3d17894e7083c608db0249f2f9c1ba3) で変更しました。`unzip` がなく tar.gz を取得する場合は、ZIP 用ではなく tar.gz 用の `distributionTarSha256Sum` を使います。
- [`mvnw.cmd`](../../mvnw.cmd)：上流のスクリプトを使用します。Git では LF で管理し、チェックアウト時に CRLF に戻します。
- [`maven-wrapper.properties`](maven-wrapper.properties)：このフォークで使用する Maven の版と、配布アーカイブごとの SHA-256 を指定します。

## 入手元と通知

- [Maven Central の配布 ZIP](https://repo.maven.apache.org/maven2/org/apache/maven/wrapper/maven-wrapper-distribution/3.3.4/maven-wrapper-distribution-3.3.4-only-script.zip)（SHA-256: `6cb584c2bc907b849a0b931d8266d3ff3214cdd3127115ed4f49fb7176413d36`）
- [上流の 3.3.4 ソース](https://github.com/apache/maven-wrapper/tree/524486aff97d0748926a977665d5befb3251ff17)：この版の [Apache License 2.0 原文](LICENSE) と [NOTICE](NOTICE) を収録しています。
