## 1. 藍牙播放控制

- [x] 1.1 新增 `VendorAvrcp`：以反射取得 `BluetoothAvrcpCtPlayerManage`，提供 `connect`、`send`、`togglePlayPause`、`resume`、`pause`，所有呼叫容錯
- [x] 1.2 在 `VendorAvrcp` 接收曲目資訊、播放進度與 A2DP 狀態的廣播，保存歌名、歌手、專輯、長度、位置、播放狀態，並提供變動時的回呼
- [x] 1.3 `AndroidManifest.xml` 加上 `BLUETOOTH`、`BLUETOOTH_ADMIN` 權限

## 2. 按鈕元件

- [x] 2.1 新增 `IconButton`：Canvas 繪製上一首、下一首、播放、暫停、音量加減的圖示，按下時變色，支援按住連續觸發
- [x] 2.2 `IconButton` 設為軟體繪圖，避免車機的硬體加速把圖示畫壞
- [x] 2.3 新增 `attrs.xml`、顏色、字串、面板背景與進度條的資源

## 3. 版面

- [x] 3.1 `activity_main.xml`：上排「音量 −／資訊區／音量 +」，下排「上一首／播放暫停／下一首」，欄寬 1 : 2.2 : 1、列高 3 : 2
- [x] 3.2 資訊區由上到下放時鐘、歌名（跑馬燈）、歌手、專輯、進度條、播放時間與音量
- [x] 3.3 套用全螢幕、橫式的主題

## 4. 畫面行為

- [x] 4.1 `MainActivity` 綁定五顆按鈕：切歌與播放暫停呼叫 `VendorAvrcp`，音量呼叫 `AudioManager.adjustStreamVolume`
- [x] 4.2 時鐘：`onResume` 註冊 `ACTION_TIME_TICK`、`ACTION_TIME_CHANGED`、`ACTION_TIMEZONE_CHANGED` 並立即更新，`onPause` 取消註冊，格式固定 `HH:mm`
- [x] 4.3 顯示歌名、歌手、專輯；文字沒變時不重設，避免跑馬燈重頭開始
- [x] 4.4 顯示進度條與「位置 / 總長度」，位置限制在 0 到總長度之間，總長度未知時不顯示時間
- [x] 4.5 播放鍵圖示跟著播放狀態切換
- [x] 4.6 顯示音量，並接收音量變動的廣播即時更新
- [x] 4.7 `onResume`／`onPause` 呼叫 `VendorAvrcp.resume()`／`pause()`

## 5. 驗證

- [x] 5.1 `gradlew assembleDebug lintDebug` 通過，lint 沒有錯誤
- [x] 5.2 在 Android 4.2.2、1024×600 的模擬器上確認版面：按鈕位置、時鐘、各行文字不重疊不截斷
- [x] 5.3 在模擬器上以 `adb shell am broadcast` 模擬曲目資訊、進度、播放狀態，確認顯示與圖示切換
- [x] 5.4 在模擬器上確認時鐘跨分鐘會更新、音量鍵會改變數字、按播放控制鍵不會當機
- [x] 5.5 實車確認：播放、暫停、上一首、下一首有效，曲目資訊與進度正確，時鐘與音量正常

## 6. 文件

- [x] 6.1 更新 `README.md`：狀態、功能、畫面配置圖、藍牙控制的做法
- [x] 6.2 `.gitignore` 加上 `pta309-probe/`（從車機帶回的報告與原廠程式不進版控）
