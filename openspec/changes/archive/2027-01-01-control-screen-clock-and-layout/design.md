## Context

目標裝置是 ASUKA PTA-309D：Android 4.2.2（API 17）、1024×600 橫式、密度 1.5，主晶片 AutoChips。`main` 目前只有專案骨架（`MainActivity` 與空的畫面）。

藍牙播放的控制方法已經在 `probe/bluetooth-control` 分支探測並在實車驗證過：

- 這台車機的藍牙音樂不走 Android 的媒體按鍵，`ACTION_MEDIA_BUTTON` 廣播、按鍵注入、`IAudioService.dispatchMediaKeyEvent` 都沒有反應。
- 有效的做法是用反射載入系統內建的 `com.autochips.bluetooth.avrcpct.BluetoothAvrcpCtPlayerManage`，`getInstance(Context)` 後呼叫 `sendAvrcpCommand(int)`（1 播放、2 暫停、3 上一首、4 下一首）。
- 曲目資訊來自廣播 `…AvrcpCtPlayerUtility.action.ACTION_MEDIA_DATA_UPDATE`，進度與狀態來自 `…ACTION_PLAYBACK_DATA_UPDATE`（毫秒，約每秒一次；狀態 1 是播放中）。
- 畫面回到前景要呼叫 `notifyResume()` 才會開始回報，離開時呼叫 `notifyRevoke()`。
- 音量用標準的 `AudioManager.adjustStreamVolume(STREAM_MUSIC)` 即可，範圍 0–30。

限制：API 17 沒有向量圖、`MediaSession`、沉浸模式；專案不用 AndroidX，零相依。

## Goals / Non-Goals

**Goals:**

- 上排「音量 −／資訊區／音量 +」、下排「上一首／播放暫停／下一首」的版面。
- 資訊區顯示時鐘、歌名、歌手、專輯、進度條與時間、音量。
- 以實車驗證過的原廠介面控制播放。

**Non-Goals:**

- 日期、星期、秒數的顯示。
- 12 小時制或依系統設定切換時間格式。
- 藍牙未連線時的提示文字。
- 專輯封面（車機的介面不提供）。
- 支援 AutoChips 以外的車機。
- 探測報告功能（留在 `probe/bluetooth-control` 分支的歷史裡）。

## Decisions

### 版面：沿用兩排三欄，只交換按鈕位置

```
┌──────────┬──────────────────────────────┬──────────┐
│          │ 21:30                        │          │
│  音量 −   │ 歌名                          │  音量 +   │
│          │ 歌手                          │          │
│          │ 專輯                          │          │
│          │ ▓▓▓▓▓▓░░░░░░░░░░             │          │
│          │ 1:23 / 3:33       音量 12/30  │          │
├──────────┼──────────────────────────────┼──────────┤
│  上一首   │          播放／暫停            │  下一首   │
└──────────┴──────────────────────────────┴──────────┘
```

欄寬比例維持 1 : 2.2 : 1，上下排高度比例維持 3 : 2。切歌與播放在下排連成一列，手從下方伸過來最好按；音量鍵在上排兩側，和資訊區裡的音量數字同一排，調整時視線不用移動。

替代方案：兩顆音量鍵並排在同一側。沒採用，因為會破壞左右對稱，資訊區也要跟著移位。

### 時鐘：放在資訊區最上方，用 `ACTION_TIME_TICK` 更新

時鐘放在資訊區第一行，字級 36sp（歌名 30sp），固定用 `HH:mm`。

更新方式是在 `onResume` 註冊 `Intent.ACTION_TIME_TICK`、`ACTION_TIME_CHANGED`、`ACTION_TIMEZONE_CHANGED` 的接收器並立刻更新一次，`onPause` 取消註冊。`ACTION_TIME_TICK` 每分鐘整點由系統送出，只能動態註冊，正好符合「畫面在前景才需要更新」。

替代方案：

- `TextClock` 元件：API 17 就有，但它會依系統的 12／24 小時設定切換格式，還要另外處理才能固定成 24 小時制，不如自己格式化單純。
- 用 `Handler` 每秒輪詢：多餘的喚醒，而且時鐘不顯示秒數。

### 資訊區加了時鐘後的垂直空間

資訊區高度約 240dp 扣掉內距。五行文字加進度條放得下，但歌手與專輯的字級各降 2sp（20sp、18sp）以留出餘裕。實際效果在模擬器上確認，放不下時優先縮小專輯那一行。

### 藍牙控制：獨立的 `VendorAvrcp` 物件，全部用反射

所有對原廠類別的接觸集中在一個 `object VendorAvrcp`，對外只提供 `connect`、`send`、`togglePlayPause`、`resume`、`pause` 與目前的曲目狀態。方法直接用名稱反射（`sendAvrcpCommand`、`notifyResume`、`notifyRevoke`、`getA2dpSinkStateValue`），每次呼叫都包 `try`，失敗只寫 log。

這樣 `MainActivity` 不需要知道原廠介面的細節，在沒有這個類別的裝置（模擬器）上也能開啟畫面。

### 播放／暫停的判斷

以最近一次回報的播放狀態決定送播放還是暫停；狀態不明時當成播放中（送暫停），因為使用者開這個 app 時通常正在播放。送出後先樂觀更新畫面上的圖示，之後由車機的回報校正。

### 按鈕圖示：Canvas 繪製並強制軟體繪圖

`IconButton` 用 `Path` 畫三角形等圖示。這台車機的硬體加速會把縮放後的 `Path` 畫壞（三角形消失），所以元件要設 `LAYER_TYPE_SOFTWARE`。這是實車上遇過的問題。

## Risks / Trade-offs

- [原廠介面是非公開的，韌體更新可能改掉] → 所有呼叫都包在 `VendorAvrcp` 並容錯；失效時時鐘與音量仍可用，規格裡有對應的情境。
- [播放控制無法在模擬器驗證] → 版面、時鐘、資訊顯示用模擬器加上模擬廣播確認；控制功能列為實車驗證的任務。
- [時鐘固定 24 小時制，不跟系統設定] → 目前只有一位使用者、一台車機，可接受；日後有需要再加設定。
- [換歌瞬間車機會先送一筆不完整的資料（專輯空白、長度還是上一首的）] → 進度位置限制在 0 到總長度之間，文字照實顯示，下一筆資料到了就會修正。
- [資訊區內容變多，字可能太擠] → 在 1024×600、240 dpi 的模擬器上目視確認，必要時調整字級。

## Open Questions

- 時鐘旁邊是否要顯示日期或星期？目前不做。
