# 上流の画像を置き換えたアイコン

上流 Subclipse から引き継いだ、個別の許諾を確認できない画像（[#7](https://github.com/updateit-co-jp/udi-subclipse/issues/7)）の代替です。
[Lucide 0.468.0](https://github.com/lucide-icons/lucide/tree/f12b0de177fbc2a6795e99be065887e72b237123) の図形を、旧画像の配色と構成に合わせて配置・着色・合成しました。旧画像の画素やパスは使っていません。

| ファイル | 役割 |
| --- | --- |
| `<bundle>/<名前>.svg` | 編集する原稿。`data-lucide` は使った Lucide アイコン名です。付いていない図形は update it, Inc. が描いたものです。 |
| `bundles/<bundle>/icons/<名前>.png` | SVG から生成し、プラグインに入れる画像です。 |
| `bundles/<bundle>/about_files/lucide/COMPOSITE.txt` | SVG から生成する帰属表です。About から参照します。 |

SVG を編集したら PNG と帰属表を生成し直してください。Python 3.9 以上の標準機能だけで動きます。

```sh
python3 releng/composite_icons.py
python3 releng/composite_icons.py --check
```

- `width`、`height`、`viewBox` は出力の画素数と同じ値にします。重ね合わせ用の画像は、寸法を変えると表示位置がずれます。
- 使える書き方は、基本図形、パス、`translate` と `scale` だけの `g`、2 色の線形グラデーション、`#rrggbb` の色です。線端は常に丸で描画します。
