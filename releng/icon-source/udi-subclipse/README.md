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

About 画面（各バンドルの `udi-subclipse.png`、32px）と、SVN パースペクティブ・同期（`svn_persp.png`、16px と高解像度用の `@2x`）に使います。
`favicon.svg` で使える図形は `rect` と `circle` だけです。Maven/Tycho のビルドは生成済みの PNG を使います。
