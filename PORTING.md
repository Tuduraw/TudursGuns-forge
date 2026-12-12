# Tudur's Guns — Forge 1.20.1 版 開発メモ

このプロジェクトは、Fabric 1.21.11 版 ([TudursGuns](https://github.com/Tuduraw/TudursGuns)、Mojang マッピング) から
**ソースを自動生成**して Forge 1.20.1 でビルドします。前提MODの Forge 版 ([tudursvehiclemod-forge](https://github.com/Tuduraw/tudursvehiclemod-forge))
と同じ仕組み・同じツールで、1.21 の API は前提MODの互換レイヤー (`com.example.tudursvehiclemod.compat`) を使います。

```
src/generated/   tools/port/port.py が生成するコード・リソース (1.20.1 名に変換済み)。直接編集しない。
                 ※ 編集した場合は必ず `port.py makepatches` で tools/port/patches に保存する
src/forge/       Forge 専用コード: エントリポイント・イベント橋渡し・このMOD用の互換クラス・1.20.1 版のクラスと mixin
tools/port/      生成ツール一式 (port.py / build_cross.py / rules.json / patches / exclude.txt / autofix.py)
libs/            前提MOD (Forge 版) の jar を置く (git 管理外)
```

## 必要なもの

- JDK 17 (ForgeGradle 6 のビルド用) と JDK 21 (生成時に Fabric 版の Loom を動かす用)
- Fabric 版 (TudursGuns) を一度ビルド済みであること (Loom キャッシュに 1.21.11 の Mojang マッピングが必要)
- 前提MOD Forge 版の jar (`libs/tudursvehiclemod-1.2.0-pre1-forge-1.20.1.jar`)

## 生成とビルド

```sh
# Fabric 版の変更を取り込む (下記「更新の流れ」)
LOOM_JAVA_HOME=/path/to/jdk21 FORGE_JAVA_HOME=/path/to/jdk17 \
  python3 tools/port/port.py update --mojmap ../TudursGuns --ref <Fabric 版のコミット> --build

# Forge 版をビルド
JAVA_HOME=/path/to/jdk17 ./gradlew build     # -> build/libs/tudursguns-0.1.0-forge-1.20.1.jar
```

| コマンド | 内容 |
|---|---|
| `update` | `generate` を実行し、生成元の Fabric 版のコミットを `tools/port/SOURCE.json` に記録。前回からの Fabric 版の変更と、変わった生成ファイルの数を表示。`--build` でそのままコンパイル |
| `generate --mojmap <dir>` | Fabric 版 (その時点の作業ツリー) から `src/generated` を作り直す。記録はしない |
| `refresh` | Loom を動かさずに、前回の変換結果へ rules と patches だけを掛け直す (rules.json を変えたとき) |
| `makepatches` | `src/generated/java` の手修正をパッチとして保存 |

`sample_addon/`・`docs/` は生成の対象外です。

## 更新の流れ (Fabric 版を変えたとき)

Fabric 版 (TudursGuns) が正です。機能の追加・修正は Fabric 版で行い、Forge 版はそこから作り直します。
Forge 版だけの修正 (1.20.1 との違いの吸収) は `rules.json`・パッチ・`src/forge` に置きます。

1. **Fabric 版をコミットする** (push 済みのブランチ・タグでも可)。
   コミット前の作業ツリーからも生成できますが、`SOURCE.json` に `"dirty": true` と記録され、同じ結果を作り直せません
2. **取り込む**:
   ```sh
   LOOM_JAVA_HOME=/path/to/jdk21 FORGE_JAVA_HOME=/path/to/jdk17 \
     python3 tools/port/port.py update --mojmap ../TudursGuns --ref <コミット> --build
   ```
   `--ref` を付けると、そのコミットを `.port/source` に書き出して使うため、Fabric 版の作業ツリーには触れません
3. **失敗したときの直し方**:
   | 症状 | 直す場所 |
   |---|---|
   | `PATCH FAILED` (`.rej` が残る) | `src/generated/java` の該当ファイルを `.rej` を見ながら直し、`.rej`/`.orig` を消して `makepatches` |
   | コンパイルエラー (1.20.1 に無い API の新規使用) | 何度も出る形なら `rules.json` に規則を足して `refresh`。1 か所なら `src/generated/java` を直して `makepatches`。1.20.1 に無い仕組みなら `src/forge/java` に代替を書く |
   | Mixin の対象が 1.20.1 に無い | `exclude.txt` に足し、1.20.1 版を `src/forge/java` に同名で書く (mixin 設定は `src/forge/resources/*.mixins.json`) |
   | 新しい mixin を Fabric 版に足した | `src/forge/resources/tudursguns(.client).mixins.json` にも足す (Fabric 版の mixin 設定はコピーされない) |
4. **確認する**: `./gradlew runServer` / `runClient` (下記「動作確認」)
5. **コミットする**: 生成ファイル・`SOURCE.json`・パッチ・規則をまとめて 1 コミットに。
   メッセージは `Sync with TudursGuns <短いハッシュ>: <内容>` とすると、どの版に対応するか追えます

前提MOD (Forge 版) が更新されたときは、`libs/` の jar を差し替え、`gradle.properties` の `tudursvehiclemod_version` を合わせてビルドし直します。
前提MOD の互換レイヤー (`com.example.tudursvehiclemod.compat`) が変わった場合は、`rules.json` の後半 (前提MODの規則の写し) も合わせます。

### 動作確認

```sh
JAVA_HOME=/path/to/jdk17 ./gradlew runServer                 # run/ に専用サーバー
JAVA_HOME=/path/to/jdk17 ./gradlew runClient -PquickPlay=<ワールド名>   # run/saves/<ワールド名> をすぐ開く
```

## 生成の仕組み (前提MODと同じ)

1. **名前の変換**: 1.21.11 の intermediary 名をキーに 1.20.1 の Mojang 名へ写すマッピングを作り (`build_cross.py`)、
   Loom の `migrateClientMappings` で全ソースを書き換え
2. **rules.json**: 1.20.1 に無い API の付け替えと、呼び出し形の違いの正規表現による書き換え。
   先頭が このMOD 用 (`_why` が `TudursGuns:` のものなど)、後ろが前提MODの規則の写し
3. **exclude.txt**: 1.20.1 では作り直したクラス (下記) を生成から外す
4. **patches**: 規則にしにくい個別の修正 (`tools/port/patches/**.patch`)
5. **リソース**: データフォルダ名とレシピの JSON 形式を変換。レシピの結果に付いた このMOD のコンポーネント
   (`tudursguns:weapon` など) は、Forge のレシピの `nbt` に同じキーで入れる (下記「アイテムのデータ」)

### 編集の手順

```sh
# src/generated を直したら必ず
python3 tools/port/port.py makepatches
```

`makepatches` をせずに `generate`/`refresh` すると、src/generated の手修正は消えます。

## 1.21.11 版との違いと対応

### アイテムのデータ・挙動

| 1.21.11 | Forge 1.20.1 |
|---|---|
| データコンポーネント (`tudursguns:weapon` 等) | 前提MODの互換 `DataComponentType`。スタックの NBT に `"tudursguns:weapon"` などのキーで保存 |
| `EQUIPPABLE`・`ATTRIBUTE_MODIFIERS`・`MAX_DAMAGE` を毎 tick 設定 | Forge のアイテムのフック (`getEquipmentSlot`・`canEquip`・`getAttributeModifiers`・`getMaxDamage`・`isDamageable`・`getMaxStackSize`) で定義から返す |
| 防具の右クリック装備 | `ArmorItem.use` で空きスロットと入れ替え |
| `AttributeModifier` の Identifier | 1.20.1 は UUID。`compat/Attrs.uuid(id)` で Identifier から決まった UUID を作る |
| 兵士の自然スポーン (Fabric の BiomeModifications) | Forge のバイオーム改変 `tudursguns:enemy_soldier_spawns` (`forge/EnemySoldierSpawns`、設定は Fabric 版と同じ config) |
| スポーンの配置条件 | `SpawnPlacementRegisterEvent` (`compat/Spawns`) |
| スポーンエッグ | `ForgeSpawnEggItem` |

### クライアント

| 1.21.11 | Forge 1.20.1 |
|---|---|
| アイテム定義 (`assets/<ns>/items/*.json`) の special モデル (`tudursguns:obj_handheld` 等) | `forge/client/SpecialItemModels` が同じ JSON を読み、`ItemRendererSpecialMixin` が描画。`base` モデルの表示変換を使い、毎フレーム描く。`has_component` の条件にも対応 |
| `SpecialModelRenderer` | `compat/client/SpecialModelRenderer` (同じ形の代替。生成コードは import だけ付け替え) |
| エンティティの描画ステート (`AimRenderState` のデータキー) | 1.20.1 版の `AimRenderState`・`LivingEntityRendererAimMixin`・`BipedEntityModelAimMixin` (エンティティから直接判定) |
| OBJ 防具の描画レイヤー (Fabric の登録コールバック) | `EntityRenderersEvent.AddLayers` で人型モデルの全レンダラーに追加 (`forge/client/TudursGunsForgeClient`) |
| 空の装備アセット (`tudursguns:none`) で頭のアイテム表示を消す | `CustomHeadLayerMixin` でこのMODの防具を頭に描かない |
| HUD の `attachElementBefore` / `replaceElement` | `compat/client/HudElementRegistry` (GUI オーバーレイと `RenderGuiOverlayEvent.Pre`) |
| 地雷探知機の枠 (Gizmos.cuboid、壁越し) | `compat/client/Outlines` |
| アイテムモデルの差し替え (防具定義の `item_model` → `minecraft:item_model` コンポーネント) | `SpecialItemModels.resolve` が防具定義の `item_model` を見て、そのアイテム定義のモデルを使う (インベントリでは 2D のアイコン) |
| GUI のアイテムは 16x16 のマスに描かれ、はみ出した部分は切れる (1.21.6 以降) | `GuiGraphicsItemClipMixin` で special モデルのアイテムをマスの範囲で切り取る |
| マウスイベント (`MouseButtonEvent`)、キーのカテゴリ | rules.json で 1.20.1 の形へ |

1.20.1 版で作り直したクラス (`exclude.txt`、同名で `src/forge/java` にある):
`AimRenderState`、`ObjArmorFeatureRenderer`、`SoldierRenderer`、mixin の `BipedEntityModelAimMixin`・`LivingEntityRendererAimMixin`・
`HeldItemRendererInvoker`・`FirstPersonBaseMixin`・`GameRendererFovMixin`。`SpecialItemModelAnimatedMixin` は不要 (1.20.1 は毎フレーム描く)。

### できないこと

- 防具の 2D の見た目 (定義の `equipment_asset`): 1.20.1 には装備アセットが無いため使われません。OBJ モデルの防具は表示されます
- 1.21.11 Fabric 用のアドオン mod (jar) は動きません。アドオンパック (データ・アセット) はそのまま読み込めます

## 確認したこと (2026-11-01)

環境: Forge 1.20.1-47.4.28、前提MOD Forge 版 1.1.1、生成元 TudursGuns `6995b72` (Mojang マッピングへの移行後)。

- 専用サーバー: 起動 (例外なし)。定義の読み込み (銃 5・アタッチメント 6・投擲物 7・地雷 4・防具 6・装備 8・銃のレシピ 34)、
  `/reload`、敵兵士の召喚、防具アイテムの NBT (`tudursguns:armor`) の保存
- クライアント (開発環境、Xvfb のソフトウェア描画):
  - 銃の一人称表示 (OBJ)・弾数の HUD・構え (一人称の照準、三人称で銃を構えるポーズ)
  - OBJ 防具: プレイヤー (ヘルメット・プレートキャリア) と防具立て (重装甲・暗視ヘルメット) で部位ごとに表示、頭にアイテムとしては描かれない
  - 敵兵士: 自分のスキン、武器を持って出現 (召喚時に装備)、プレイヤーを攻撃する
  - 画面: 銃の作業台・兵士詰所 (ブロックの右クリック)
  - インベントリのアイコン (銃・投擲物・防具・ブロック)
- 未確認: 射撃・投擲・地雷・兵士詰所の出撃と経路、スコープの画面、アドオンパック (sample_addon) の読み込み

## 修正 (2026-11-02)

- アイテムのアイコンがマスからはみ出す・ずれる: 防具定義の `item_model` (インベントリ用の 2D アイコン) が使われず、OBJ モデルが
  大きく描かれていた。`SpecialItemModels` で対応し、ほかの OBJ アイテムも GUI ではマスの範囲で切り取る (1.21.6 以降と同じ)
- 兵士詰所などの画面にスロットの枠が無い: Fabric 版の不具合 (詰所はスロットを平らな灰色で塗っていた)。Fabric 版で
  共通の `SlotBackground` (へこんだ枠) に揃え (`705a4ca`)、`update` で取り込んだ
- 更新の流れ: `port.py update` と `SOURCE.json` を追加
- 確認: 全アイテム 36 種を持ったインベントリ、兵士詰所・銃の作業台・武器作業台の画面 (開発環境クライアント)

## 同期 (2026-11-21、TudursGuns `4d288ba`)

- 弾薬アイテム (収録武器の専用弾薬・汎用弾薬・`"ammo": "none"`) を `port.py update` で取り込み。手直しは不要だった
- 確認 (開発環境クライアント): 弾薬なしでのリロード (「弾薬がありません」)、Pistol Rounds 2 個でリボルバーに 6 発装填 (1 個消費)、
  弾薬設定のないアドオン武器に汎用弾薬 1 個で 30 発装填、`"ammo": "none"` の武器は汎用弾薬を持っていても再装填できない、ツールチップの使用弾薬表示

## 同期 (2026-12-12、TudursGuns `f1b58a8`)

- 前提MOD: Forge 版 1.2.0-pre1 (`libs/tudursvehiclemod-1.2.0-pre1-forge-1.20.1.jar`、`gradle.properties` の `tudursvehiclemod_version`)。
  Fabric 版は前提MOD 1.2.1 で開発。このMODが使う API (曳光弾 `WeaponEffects` など) は 1.2.0-pre1 にもあり、そのまま動く
- 取り込んだ内容: 曳光弾の比率対応、不具合とパフォーマンスの修正 (Fabric 版のコミット参照)
- 手直し:
  - 兵士詰所のスロット判定 (`SoldierPostBlockEntity.mayPlace`/`isFood`): 1.20.1 には装備・使用後アイテムのコンポーネントが無いため、
    防具の部位は `getEquipmentSlotForItem`、使用後に器が残る食べ物はシチュー類と `hasCraftingRemainingItem` で判定 (パッチ)
  - 防具・武器のコンポーネントの確認 (`ArmorItem`/`HandheldWeaponItem`): Forge 版は 1.20.1 のフックで返すため、コンポーネントの有無の確認を外した (パッチ)
  - `EntityType.getSpawnAABB` → `getAABB` (rules.json)
  - HUD: `VanillaHudElements.SLEEP`、`HudElementRegistry.addFirst` を追加。1.20.1 は HUD 非表示 (F1) のとき GUI の描画そのものを
    行わないため、睡眠のフェードの前に付けた要素 (煙・閃光で視界を塞ぐもの) は、F1 の間だけ世界の描画の最後 (`AFTER_LEVEL`) に描く
- 確認 (開発環境): 専用サーバーで兵士詰所 (兵士の出撃・ゾンビの撃破、ホッパーからパン以外 (シチュー・土・はちみつ) を受け付けない)。
  クライアントで射撃 (構えて連射)、煙の中で F1 を押しても視界が塞がれる、インベントリのアイコン
