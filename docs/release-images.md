# 更新サイトに含まれる画像を照合する

公開予定の **ZIP ごと** に、配布物の画像と[対応するソース](release-source.md)を突き合わせます。
通常の p2 ZIP（plugins/）と、配布用 Dropins ZIP（subclipse/eclipse/plugins/）の直下にあるバンドルを照合します。
同じ絵でもプラグインが違えば参照できる通知も異なるため、ハッシュでまとめず、収録先ごとに1行を出力します。
これは [#7](https://github.com/updateit-co-jp/udi-subclipse/issues/7) の確認材料で、配布許諾の判定ではありません。

## 実行

Python 3.9 以上と Git を使用します。下記の固定コミット2件を参照できる、このフォークのチェックアウトで実行してください。
`--source` を省略した場合、スクリプトを含むリポジトリのルートが照合先です。

```sh
python3 releng/site_images.py "$SITE_ZIP" --source "$SOURCE_ROOT" > images.tsv
```

TSV の `archive` と `entry` が ZIP 内の収録先です。`!` は入れ子のアーカイブ境界です。
`sha256` は展開した画像の値、`source` はソースルートからの相対パスです。
`origin`、`change`、`terms`、`evidence` は、出所・改変・通知で示された条件・照合対象の資料です。
**`status` と一緒に**読んでください。資料欄があっても照合に失敗している場合があります。

| 終了値 | 状態 | 次の確認 |
| --- | --- | --- |
| 1 | `retired`、`source-gap`、`unclassified`、読み取り失敗、エントリー名の重複、画像なし | 旧素材の混入、ソース違い・欠落、新素材の根拠、入力を確認。 |
| 2 | `needs-review`、`notice-gap` | 個別の許諾・例外が未確認、または必要な帰属資料と照合できない。 |
| 0 | 全行 `matched` | 指定の画像・資料の照合のみ完了。別途、配布形態と表示を確認。 |

## 証跡の読み方

- [上流の固定版](https://github.com/subclipse/subclipse/tree/776381af0ad1174e5db82f052194c71a7fb0cce4)と同じパス・内容の画像でも、個別の根拠がなければ `needs-review` です。
  プラグイン全体の About は個々の画像の許諾・例外を証明しません。
  旧 TortoiseSVN セットと、その画像を重ねた `merge_aborted.gif` は、旧版とバイト一致すれば別名でも `retired` です。
- [置換時の固定版](https://github.com/updateit-co-jp/udi-subclipse/tree/f0605016b297a62c599103f6179617f88b1a46e5)の Lucide 画像は
  [変換元 SVG と手順](../releng/icon-source/README.md)、変換済み PNG、帰属表、ISC・Feather MIT の通知と照合します。3文書とも同じ JAR 内の About から相対リンクで参照できることが必要です。
- 上流の画像を置き換えたアイコンは、[改造した SVG](../releng/icon-source/composite/README.md)から描き直した画素と一致し、帰属表と Lucide・Feather の通知が About からリンクされていることを確認します。
- udi-subclipse の製品アイコンは、このフォークで作成した [SVG と生成手順](../releng/icon-source/udi-subclipse/README.md)から PNG を再生成し、バイト一致を確認します。
- Subversive は [#36 の対応表](https://github.com/updateit-co-jp/udi-subclipse/blob/356a7f7df8c221d0da990c2c71b33b9c22f55a3c/bundles/subclipse.ui/about_files/subversive/ATTRIBUTION.html)の SHA-256 欄で、原版のパスを確認できます。同じ JAR 内の About から対応表への相対リンクを確認し、対応表、上流 About、EPL 本文を固定した値で照合します。
- Silk 1.3 は [#45](https://github.com/updateit-co-jp/udi-subclipse/pull/45) の2点について、該当 JAR の About の本文に作者・ファイル名があること、原典 PNG と CC BY 2.5 の URL が実際のリンク先であることを確認します。HTML コメントや属性値だけにある著者名、スクリプト・スタイル・テンプレート内の記載は根拠にしません。
  Graph の場合は About が同梱の `about_files/silk/readme.txt` にリンクしていることと、その内容が[上流 Subclipse の固定版にある通知](https://github.com/subclipse/subclipse/blob/776381af0ad1174e5db82f052194c71a7fb0cce4/bundles/subclipse.graph/icons/readme.txt)と一致することも確認します。Merge 単独にはこの文書を要求しません。

対象は ZIP と内部の JAR・ZIP 中で画像の拡張子を持つファイルです。画像の加工や再圧縮による類似、文書への埋め込み、実行時の表示やリンクの利用可否は判定しません。
ソース・版・資料を変更する場合は、先に原典を確認し直し、照合値と [回帰試験](../releng/tests/test_site_images.py) を更新してください。
許諾や例外を確認できないものは公開前に個別検討し、必要なら差し替えまたは除外してください。
