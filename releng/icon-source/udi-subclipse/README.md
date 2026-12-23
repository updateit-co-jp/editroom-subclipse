# udi-subclipse の製品アイコン

update it, Inc. がこのフォークのために作成した図形です。本家 Subclipse や Lucide の画像は使っていません。

| ファイル | 用途 |
| --- | --- |
| `mark.svg` | 製品アイコン。gh-pages の `mark.svg` と同じ内容です。 |
| `banner.svg` | gh-pages の `banner.png`（1280×640）の原稿。文字は IBM Plex Sans JP で、表示時に Google Fonts から読み込みます。 |
| `favicon.svg` | プラグイン内で使う小さいアイコンの原稿。16px でも潰れないよう、要素の太さを変えています。 |

プラグイン用の PNG は、Python 3.9 以上の標準機能だけで生成します。

```sh
python3 releng/product_icon.py
python3 releng/product_icon.py --check
```

製品固有の画像（`udi-subclipse.png`、32px）と、SVN パースペクティブ・同期（`svn_persp.png`、16px と高解像度用の `@2x`）に使います。

本体・Revision Graph・Mylyn の About ボタンには、[MC-Chappy の公開リリース v1.0.0-dev003](https://github.com/updateit-co-jp/editroom-mc-chappy/blob/v1.0.0-dev003/plugins/jp.updateit.editroom.mcchappy.ui/icons/about.png) の 32px PNG を `about_files/editroom-about.png` として同じバイトのまま同梱します。Eclipse は提供元の表示名と画像の内容でボタンをまとめるため、別々に再生成しません。この画像だけの通知は、各 `about_files/EDITROOM-ABOUT-LICENSE.txt` にあります。エディターや各製品の画面上のアイコンは変えません。
`favicon.svg` で使える図形は `rect` と `circle` だけです。Maven/Tycho のビルドは生成済みの PNG を使います。
