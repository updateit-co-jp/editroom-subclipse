# Lucide menu icons

The checked-in SVGs and Lucide license are byte-for-byte from
[Lucide 0.468.0](https://github.com/lucide-icons/lucide/tree/f12b0de177fbc2a6795e99be065887e72b237123)
(tag `0.468.0` at commit `f12b0de177fbc2a6795e99be065887e72b237123`). The Feather MIT
notice is from [Feather v4.29.2](https://github.com/feathericons/feather/blob/v4.29.2/LICENSE).
The Lucide license acknowledges the portions derived from Feather.
The notice next to each icon set records its assets and keeps both licenses
regardless of the exact ancestry of an individual icon.

Generate the Eclipse-compatible 16px PNG files with [resvg 0.45.1](https://github.com/linebender/resvg/releases/tag/v0.45.1):

```sh
python3 releng/icon-source/generate.py --resvg /path/to/resvg
python3 releng/icon-source/generate.py --resvg /path/to/resvg --check
```

Keep the attribution and license texts alongside the PNG files. The command also copies these notices to each bundle's `about_files/lucide/` directory so Eclipse can open the links from Installation Details without a network connection. The `--check` option verifies that these copies are byte-identical.

Regular Maven/Tycho packaging uses the checked-in PNG files and needs no renderer or extra network request. Graph and Merge carry their own small copies because the p2 bundles can be delivered separately. The darker stroke and light surround preserve contrast without asking Eclipse to tint bundled images.
