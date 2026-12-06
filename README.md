<div align="center">

<img src="branding/icon_science_c.svg" width="96" height="96" alt="Panta icon" />

# Panta

**PixelBoard（Gboard Mod）の日本語変換エンジンを、ローカル AI 補正（Zenz）付き Mozkey に差し替えた Android キーボード**

![Platform](https://img.shields.io/badge/Platform-Android%20(arm64--v8a)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Min SDK](https://img.shields.io/badge/Min%20SDK-29%20(Android%2010%2B)-blue?style=flat-square)
![Root](https://img.shields.io/badge/Root-Not%20Required-success?style=flat-square)
![License](https://img.shields.io/badge/License-GPL--3.0-lightgrey?style=flat-square)

</div>

---

## 概要

**Panta** は、Gboard 拡張 Mod である [PixelBoard](https://github.com/Akshayykadam/PixelBoard) に、Mozc ベースの日本語入力ソフトウェア [Mozkey](https://github.com/koyasi777/mozkey)（ライブ変換 + オンデバイス AI 文脈補正 **Zenz**）を移植・統合した Android 用 IME プロジェクトです。

Gboard / PixelBoard の打ちやすさ・Voice Typing・AI Writing Tools・Material 3 Expressive デザインをそのまま活かしつつ、日本語入力エンジンだけを `MozcJni` フック経由で Mozkey へ置き換えて動作します。

- **独立パッケージ名 (`dev.mozkey.pixelboard`)**: 純正 Gboard や通常の PixelBoard と共存インストール可能（Root 不要）
- **完全ローカル推論**: Zenz による文脈補正は端末内（`libzenz.so` / `llama.cpp`）で完結

> [!NOTE]
> 本プロジェクトは非公式の個人開発・移植プロジェクトです。Google LLC（Gboard / Google 日本語入力 / Mozc）、PixelBoard 開発者、Mozkey 開発者の公式配布物ではありません。

---

## 主な機能

### 1. Mozkey エンジン統合（`MozkeyBridge`）
- 起動時に Gboard の `MozcJni` ロード処理へフックし、APK 内の `libmozkey.so` と `mozc.data` を展開して日本語変換エンジンを Mozkey へ差し替え
- Mozkey 独自の**遅延付きライブ変換**を Android 上で再現

### 2. オンデバイス Zenz 文脈補正（`libzenz.so`）
- デスクトップ版 Mozkey の外部 `llama-server` 構成に代わり、Android 向けに `llama.cpp` をインプロセス C API 化した `libzenz.so` を同梱
- `zenz-v3.2-small-Q5_K_M.gguf` モデルをバックグラウンドスレッドで展開し、プロンプトの KV キャッシュを再利用しながら高速に文脈補正を実行

### 3. 文節ストリップ & ルビ表示（`SegmentStrip`）
- キーボード上部に現在の変換文節と**読み（ルビ）**を表示
- 変換確信度が低い文節をハイライト表示し、タップで対象文節にフォーカスして Gboard の候補バーから再変換可能
- 隣接文節の**結合（`+`）・分割戻し（`↶`）**、一時英字入力（Shift 英語）からのひらがな復帰（`あ`）、その場確定（`✓`）に対応
- 候補選択時のみ Gboard の候補バーを露出させるスプリングアニメーションと、最大 1〜4 行の折り返し表示に対応

### 4. ソフト確定（`SoftCommit`）
- `InputConnection` をラップして `onUpdateSelection` の整合性を保つことで、Android の編集欄に下線付き未確定文字列を残さず直接文字を書き出しながら、文節タップや再変換・追記を継続可能

### 5. Mozkey 専用設定画面（`Mozkey 設定`）
- 設定一覧（「詳細設定」の直後）に **`Mozkey 設定`** エントリーを追加
- 上段ストリップ表示（候補欄の自動非表示、最大行数）、ライブ変換開始文字数、句読点・記号スタイル、Shift 切り替え、自動変換 / 直接確定文字、学習制御、予測・特殊変換、Zenz 詳細パラメータを設定可能

### 6. PixelBoard ベース機能 & 内蔵テーマ
- PixelBoard の各種機能（Rambler 音声入力、AI Writing Tools、Camera OCR、拡張クリップボード等）を継承
- テーマピッカーに内蔵カラーテーマ **`Science`** を追加

---

## インストール方法（ビルド済み APK を使う場合）

1. [GitHub Releases](https://github.com/nanbeimerco/PixelBoard-Mozkey/releases) から最新の `Panta-vX.Y.Z.apk` をダウンロードします。
2. 端末にインストールします（別パッケージ ID のため、既存の Gboard を上書きせず共存できます）。
3. Android の **設定 → システム → キーボード → 画面キーボード** から **Panta** を有効化し、入力切り替えで選択します。
4. （任意）キーボードの設定メニュー内の **「Mozkey 設定」** から、ライブ変換や **Zenz（AI による変換補正）** を好みに合わせて有効化・調整してください。

> [!IMPORTANT]
> 本 APK にはネイティブライブラリおよび Zenz 量子化モデル（`.gguf`）が含まれるため、APK サイズは約 163 MB 前後になります。対応アーキテクチャは `arm64-v8a` のみです（Zenz 補正は ARMv8.2-A `dotprod` + `fp16` 対応端末で動作し、非対応端末では自動で無効化されます）。

---

## リポジトリ構成 & アーキテクチャ概要

```text
Panta/
  ├── branding/
  │     └── icon_science_c.svg        # Panta アプリアイコン SVG
  ├── patches/
  │     ├── mozkey.patch              # koyasi777/mozkey への Android / Bridge 対応差分
  │     └── pixelboard.patch          # Akshayykadam/PixelBoard へのパッケージ変更差分
  └── native-build/
        ├── build_in_docker.sh        # Mozkey (libmozc.so / mozc.data) Docker ビルドスクリプト
        ├── zenz/                     # llama.cpp ベース インプロセス Zenz 推論ラッパー
        │     ├── CMakeLists.txt
        │     ├── build.sh
        │     ├── zenz_android.cpp
        │     └── zenz_cli.cpp
        └── bridge/                   # Gboard DEX / Manifest / ARSC 注入 & Bridge 実装
              ├── build_patched.sh
              ├── rebuild_install.sh
              ├── java/dev/mozkey/bridge/   # MozkeyBridge / SegmentStrip / SoftCommit / Settings
              ├── tool/                     # InjectBridge / AddSettingsEntry / AddTheme / RebrandApp 等
              ├── icon/                     # 設定アイコン & アプリアイコン生成スクリプト
              └── theme/make_theme.py       # Science テーマ生成スクリプト
```

```text
PixelBoard.apk (Gboard + PixelBoard patches)
  ├── Rebranding & Adaptive Icon (RebrandApp / make_app_icon.py)
  │     ├── App Name: Panta / Panta Settings / Panta Spell Checker
  │     └── Launcher Icon: branding/icon_science_c.svg (5-density WebP + Monochrome Vector)
  ├── DEX Patch (InjectBridge)
  │     ├── MozcJni.a()                         ──▶ MozkeyBridge.bind()  (エンジン差し替え)
  │     ├── LatinIME.getCurrentInputConnection()──▶ SoftCommit.wrap()
  │     └── onUpdateSelection / onComputeInsets ──▶ SoftCommit / SegmentStrip
  ├── Bridge Classes (dev.mozkey.bridge.*)
  │     ├── MozkeyBridge.java          (JNI バインド / asset 展開 / Zenz 起動)
  │     ├── SegmentStrip.java          (文節・ルビ表示 / 結合・フォーカス UI)
  │     ├── SoftCommit.java            (ソフト確定 InputConnectionWrapper)
  │     └── Settings.java / SettingsActivity.java (設定 UI & config 反映)
  └── Bundled Assets (assets/mozkey/)
        ├── libmozkey.so               (Mozkey + Mozc JNI エンジン / arm64-v8a / stripped)
        ├── mozc.data                  (OSS 変換辞書データ)
        ├── libzenz.so                 (llama.cpp ベース推論ライブラリ)
        └── zenz.gguf                  (Zenz 量子化モデル)
```

---

## ビルド方法（開発者向け）

### 必要な環境・事前準備
- **OS**: Linux / Windows（Git Bash または WSL）
- **Docker**: `libmozkey.so` および `mozc.data` の Bazel ビルド用
- **Android SDK / NDK**: Platform Android 36、Build-Tools `36.1.0`、NDK `29.0.14206865`、CMake `3.22.1`
- **Java (JDK 11+) / Python 3（Pillow）**
- **用意が必要な外部ソース・ファイル**（本リポジトリには含まれません）:
  - [koyasi777/mozkey](https://github.com/koyasi777/mozkey)（`mozkey-main/mozkey-main/` に配置し、`patches/mozkey.patch` を適用）
  - [Akshayykadam/PixelBoard](https://github.com/Akshayykadam/PixelBoard)（`PixelBoard-main/PixelBoard-main/` に配置し、`patches/pixelboard.patch` を適用）
  - [ggml-org/llama.cpp](https://github.com/ggml-org/llama.cpp) (`v0.7.0`、`native-build/zenz/llama.cpp/` に配置し、Mozkey 同梱の `llama-vocab-gpt2-small-japanese-char.patch` を適用)
  - 対象バージョンの純正 `gboard.apk`（`PixelBoard-main/PixelBoard-main/input/gboard.apk` に配置）
  - Zenz GGUF モデルファイル（`Miwa-Keita/zenz-v3.2-small-gguf` の `zenz-v3.2-small-Q5_K_M.gguf`）

### ビルド手順

1. **外部リポジトリの取得とパッチ適用**
   ```bash
   # Mozkey
   git apply --directory=mozkey-main/mozkey-main patches/mozkey.patch

   # PixelBoard
   git apply --directory=PixelBoard-main/PixelBoard-main patches/pixelboard.patch

   # llama.cpp (v0.7.0 + Mozkey tokenizer patch)
   git clone --branch v0.7.0 --depth 1 https://github.com/ggml-org/llama.cpp.git native-build/zenz/llama.cpp
   git -C native-build/zenz/llama.cpp apply ../../../mozkey-main/mozkey-main/src/mac/installer/zenz_runtime/patches/llama-vocab-gpt2-small-japanese-char.patch
   ```

2. **Mozkey ネイティブエンジン & 辞書データのビルド（Docker）**
   ```bash
   # Linux コンテナ内で //android/jni:mozc.arm64 と //data_manager/oss:mozc_dataset_for_oss をビルド
   bash native-build/build_in_docker.sh
   ```
   出力された `libmozc.so` を `native-build/bridge/libmozkey.so`、`mozc.data` を `native-build/bridge/mozc.data` に配置します。

3. **Zenz 推論ライブラリ (`libzenz.so`) のビルド**
   ```bash
   bash native-build/zenz/build.sh
   ```

4. **PixelBoard ベース APK の生成**
   `PixelBoard-main/PixelBoard-main` 配下でベースとなる `output/PixelBoard.apk` をビルドします。

5. **Panta ブリッジ注入・リブランディング・再パッケージング**
   ```bash
   # 例: Panta-v1.0.4.apk を生成（既存 APK は上書きされません）
   bash native-build/bridge/build_patched.sh v1.0.4
   ```
   成功すると `native-build/bridge/out/Panta-v1.0.4.apk` が生成されます。
   （ベース動作確認バージョン: Gboard `18.6.9.1002251336-release-arm64-v8a` / PixelBoard `1.3.7`）

> [!TIP]
> `mozkey-main` の C++ ソース変更後、Docker コンテナ (`mozkey-build`) を使って増分ビルド〜APK 再生成まで一括で行う場合は `native-build/bridge/rebuild_install.sh` を利用できます。

---

## クレジット・ライセンス

本プロジェクトは以下のオープンソースプロジェクトの成果物を組み合わせて構築されています。

- **[PixelBoard](https://github.com/Akshayykadam/PixelBoard)** by Akshay Kadam — Licensed under **GPL-3.0**
- **[Mozkey](https://github.com/koyasi777/mozkey)** by koyasi777 — Based on [google/mozc](https://github.com/google/mozc), Licensed under **BSD 3-Clause**
- **[llama.cpp](https://github.com/ggml-org/llama.cpp)** — Licensed under **MIT License**

本リポジトリの公開コードは、PixelBoard のライセンス条件に従い **GNU General Public License v3.0 (GPL-3.0)** のもとで公開されます（[`LICENSE`](LICENSE)）。サードパーティの著作権表示およびライセンス条項は [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) を参照してください。

---

## 免責事項

- 本ソフトウェアは非公式の改変・移植版であり、無保証（AS-IS）で提供されます。
- 利用中の不具合・データ損失・端末の動作不良等について、開発者およびベースプロジェクトの作者は一切の責任を負いません。
- ご利用の地域・利用規約および配布モデルのライセンス条件を確認のうえ、自己責任でご利用ください。
