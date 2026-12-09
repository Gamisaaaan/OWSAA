# Pocket Cosmos v0.8 · 機能拡張 Phase 3

Android 8.0（API 26）以降で動くピクセルアートの太陽系時計です。ホーム画面には太陽と8惑星、24時間表記の時刻、日付と曜日を表示します。

## インストールとウィジェットの追加

すでにPocket Cosmosを使っている端末でPhase 3を試す場合は、GitHub Actionsの **Pocket-Cosmos-Phase-3-preview** を展開して `app-preview.apk` を入れます。**Pocket Cosmos Phase 3** が別アプリとして追加されます。元のアプリや旧プレビューの設定・ウィジェットを残したまま試せます。

1. スマートフォンのファイルアプリで、プレビュー版なら `app-preview.apk`、通常版なら `app-debug.apk` を開きます。確認画面が表示されたら、APKを開いたアプリに「この提供元のアプリを許可」を設定してインストールします。
2. ホーム画面の空き場所を長押しし、**ウィジェット** からインストールしたアプリを選びます。ウィジェットを長押しして、4×2から4×3などにサイズを変更できます。
3. ウィジェットをタップするとシミュレーターが開きます。惑星をタップすると詳細が表示されます。速度と一時停止の状態は配置した全ウィジェットで共通です。
4. **ウィジェット設定**で惑星画像の更新間隔を30分・1時間・6時間から選べます。

## Phase 1の使い方

ホーム画面にウィジェットを置いてアプリの **ウィジェット設定** を開き、表示を変更するウィジェットを選びます。対象のウィジェットをタップしてアプリを開くと、そのウィジェットが選択されます。太陽系・惑星フォーカス・恒星とブラックホール・星座マップ・宇宙船HUDを、置いたウィジェットごとに選べます。

- 時計の位置、色、文字サイズ、日付と曜日の表示を変更できます。太陽系では惑星の表示と星の密度を切り替えられます。
- 太陽や惑星をアプリでタップすると拡大画面が開きます。ピンチまたは拡大・縮小ボタンで倍率を変更し、衛星のボタンから衛星の拡大画面を開けます。図の大きさと衛星軌道は観賞用です。
- 宇宙船HUDにはバッテリーの残量・充電状態とゲージを表示できます。縦長の配置では、選択中のモードと公転速度も表示できます。残量が取得できない場合は「—」を表示します。

天体の諸元は丸めた概算値です。[NASAの太陽データ](https://science.nasa.gov/sun/facts/) [JPLの惑星データ](https://ssd.jpl.nasa.gov/planets/phys_par.html) [JPLの衛星データ](https://ssd.jpl.nasa.gov/sats/phys_par/) [JPLの衛星軌道要素](https://ssd.jpl.nasa.gov/sats/elem/)

## Phase 2の使い方

- **恒星・ブラックホールを見る** から、ブラックホール、赤色矮星、赤色巨星、青色超巨星、白色矮星、中性子星、パルサーを選べます。アプリでは表示速度を変え、一時停止できます。情報パネルの物理データは代表例の概算値で、円盤や光のアニメーションは模式表現です。
- ウィジェットの **恒星・ブラックホール** モードでは、天体を1つ選んで時計と並べて表示できます。画像は設定した間隔で更新されます。
- **ウィジェット設定 → 架空の宇宙イベント** でOFF・少なめ・普通・多めを選べます。太陽系と宇宙船HUDに流れ星、彗星、太陽フレア、流星群、宇宙塵、オーロラ風の演出が現れます。ウィジェットでは更新時の静止画、アプリの太陽系画面ではアニメーションで表示します。出現する演出は時刻から決まり、実際の観測情報とは独立しています。

## Phase 3の使い方

- **星座マップ** でオリオン座、おおぐま座、こぐま座、カシオペヤ座、はくちょう座、こと座、さそり座、しし座を選べます。線と星の名前は個別に切り替えられます。星の配置は模式図で、季節は北半球での見ごろの目安です。ウィジェットの星座マップでは画像を通常の間隔で更新します。
- **実際の天文イベント** から観測地域を手動で選びます。同梱した日食、月食、流星群、惑星の接近・衝・合、彗星の記録をオフラインで読めます。日数は端末の実際の時刻で計算します。時刻が確認できた記録は端末のタイムゾーンで表示し、日付のみの記録はUTCを明記します。
- **天文イベントの通知** をオンにすると選択地域の今日と翌日の予定を通知します。Android 13以降では通知の許可が必要です。確認はWorkManagerで約12時間ごとに行い、省電力制御によって遅れることがあります。
- 縦長の宇宙船HUDには、選択地域の次の天文イベントと残り日数を表示できます。収録データは最終更新から90日以上経過すると古い情報として表示します。

観測地点の自動判定と天文データの自動更新は未実装です。NASAの食の予報表、IMOの流星群暦、In-The-Sky.orgの予報から、日時と条件を確認できた記録を同梱しています。各記録の出典はアプリから開けます。[NASAの日食予報](https://eclipse.gsfc.nasa.gov/solar.html) [NASAの月食予報](https://eclipse.gsfc.nasa.gov/LEdecade/LEdecade2021.html) [IMOの流星群暦](https://www.imo.net/resources/calendar/) [In-The-Sky.org](https://in-the-sky.org/)

## 音楽と公転を同期する

シミュレーターで **曲を選ぶ** を押し、端末内の音声ファイルを選びます。再生中は低音やビートに合わせて公転速度が変わり、外側の惑星も目に見えて動きます。そのままホーム画面に戻ると、画面点灯中はウィジェットの惑星画像を通常の更新間隔を待たずに毎秒最大約12回更新します。実際の表示頻度はランチャーや端末によって変わります。

公転速度が変わるときは、惑星がその時点の位置から動き続けます。音楽はアプリ内や再生通知から停止でき、再生が終わると通常の更新間隔と速度に戻ります。マイク権限は不要です。選んだ曲の音をPocket Cosmos内で分析します。

### Spotifyなど他のアプリとの連動

1. Pocket Cosmosの **音楽と同期 → Spotifyなどの再生と連動** をオンにします。
2. **通知へのアクセスを開く** を押し、Androidの設定で **Pocket Cosmos** を許可します。Androidが制限付き設定としてブロックする場合は、端末の **アプリ情報 → ⋮ → 制限付き設定を許可** を確認してください。
3. Spotifyなどで曲を再生し、ホーム画面に戻ります。再生を始めると惑星が徐々に速く回り、一時停止すると通常の速度に戻ります。

外部アプリの連動では、Androidの再生状態を使用します。音声の取り込み、Spotifyへのログイン、マイク権限は不要です。再生状態をAndroidに公開するアプリに対応します。Pocket Cosmosで曲を再生している間は、アプリ内の曲が優先されます。

画面を点灯したりアプリに戻ったりすると、再生状態とウィジェットの更新を再確認します。一時的に接続や画像の更新が途切れた場合は自動で再試行します。

同じ署名鍵で通常版を更新した場合は既存の設定を引き継ぎます。GitHub ActionsのデバッグAPKとインストール済みの版で署名が異なる場合は、既存データを残せる別インストール用のプレビューAPKを使用してください。

## スマートフォンからGitHub Actionsでビルド

ソース一式をGitHubリポジトリの既定ブランチに登録し、ブラウザで **Actions → Android debug APK → Run workflow** を選びます。完了画面の **Artifacts → Pocket-Cosmos-debug** には `app-debug.apk`、**Pocket-Cosmos-Phase-3-preview** には `app-preview.apk` が入っています。操作ボタンが見当たらない場合は、ブラウザのPC版表示を試してください。

このリポジトリの **Code → Download ZIP** からソースを取得できます。ZIPを `Pocket-Cosmos-v0.8-source.zip` に改名してAndroidの `Download` に入れると、スマートフォンのTermuxから別の空リポジトリへ登録できます。`termux-setup-storage` でファイルアクセスを許可してください。

```sh
pkg install git gh unzip
termux-setup-storage
mkdir -p ~/pocket-cosmos
unzip ~/storage/downloads/Pocket-Cosmos-v0.8-source.zip -d ~/pocket-cosmos
cd ~/pocket-cosmos/OWSAA-main
gh auth login --hostname github.com --git-protocol https --web --scopes workflow
gh auth setup-git
git init -b main
git config user.name "GitHubで使う名前"
git config user.email "GitHubで使うメールアドレス"
git add .
git update-index --chmod=+x gradlew
git commit -m "Add Pocket Cosmos"
git remote add origin https://github.com/アカウント名/リポジトリ名.git
git push -u origin main
```

ローカルでビルドする場合はJDK 17とAndroid SDK Platform 35、Build Tools 35.0.0を用意します。

```sh
./gradlew testDebugUnitTest assembleDebug
```

APKの出力先は `app/build/outputs/apk/debug/app-debug.apk` です。
プレビュー版は `./gradlew assemblePreview` で `app/build/outputs/apk/preview/app-preview.apk` に生成されます。

## 動作

公転速度の初期値は10,000倍です。公転周期とDataStoreに保存した時刻から円軌道上の位置を計算します。初期位相、表示サイズ、軌道間隔は観賞用です。時計は端末のローカルタイムゾーンに追従します。WorkManagerの画像更新はAndroidの省電力制御により遅れることがあります。
