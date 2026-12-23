# Run: offline  device=sdk_gphone64_x86_64 api=34 size=Physical size: 1080x2400
Performing Streamed Install
Success


## cold_first_run
  network OFF
- shot 001-offline-first-launch.jpg
  ui: Pixel Launcher isn't responding [540,1099] | Close app [540,1233] | Wait [540,1359]
  NOT FOUND: 'Shorts'
- shot 002-offline-Shorts.jpg
  ui: Pixel Launcher isn't responding [540,1099] | Close app [540,1233] | Wait [540,1359]
  NOT FOUND: 'Subscriptions'
- shot 003-offline-Subscriptions.jpg
  ui: Pixel Launcher isn't responding [540,1099] | Close app [540,1233] | Wait [540,1359]
  NOT FOUND: 'You'
- shot 004-offline-You.jpg
  ui: Pixel Launcher isn't responding [540,1099] | Close app [540,1233] | Wait [540,1359]
  NOT FOUND: 'Home'
- shot 005-offline-Home.jpg
  ui: Pixel Launcher isn't responding [540,1099] | Close app [540,1233] | Wait [540,1359]
  NOT FOUND: 'Search'
  SCENARIO ERROR (harness):
```
{result.data}")
uiautomator2.exceptions.AdbBroadcastError: broadcast ADB_KEYBOARD_INPUT_TEXT failed: None

During handling of the above exception, another exception occurred:

Traceback (most recent call last):
  File "/home/runner/work/yt-mini/yt-mini/testing/harness.py", line 243, in scenario
    fn()
    ~~^^
  File "/home/runner/work/yt-mini/yt-mini/testing/plans/offline.py", line 10, in cold_first_run
    tap("Search", area=top_area); d.send_keys("test", clear=True); time.sleep(2); ime_search(); shot("offline-search"); back(); back()
                                  ~~~~~~~~~~~^^^^^^^^^^^^^^^^^^^^
  File "/home/runner/.local/lib/python3.14/site-packages/uiautomator2/__init__.py", line 1784, in send_keys
    InputMethodMixIn.send_keys(self, text)
    ~~~~~~~~~~~~~~~~~~~~~~~~~~^^^^^^^^^^^^
  File "/home/runner/.local/lib/python3.14/site-packages/uiautomator2/_input.py", line 135, in send_keys
    return self(focused=True).set_text(text)
           ~~~~~~~~~~~~~~~~~~~~~~~~~~~^^^^^^
  File "/home/runner/.local/lib/python3.14/site-packages/uiautomator2/_selector.py", line 508, in set_text
    self.must_wait(timeout=timeout)
    ~~~~~~~~~~~~~~^^^^^^^^^^^^^^^^^
  File "/home/runner/.local/lib/python3.14/site-packages/uiautomator2/_selector.py", line 493, in must_wait
    raise UiObjectNotFoundError({'code': -32002, 'data': str(self.selector), 'method': 'wait'})
uiautomator2.exceptions.UiObjectNotFoundError: {'code': -32002, 'data': 'Selector [focused=True]', 'method': 'wait'}

```
- shot 006-cold_first_run-error.jpg
  ui: Pixel Launcher isn't responding [540,1099] | Close app [540,1233] | Wait [540,1359]
  (cold_first_run: no crash, 76s)

## reconnect
  network OFF
- shot 007-before-reconnect.jpg
  ui: You're offline [540,1222] | You're offline. Check your connection and try again. [540,1295] | Retry [540,1424] | Watch your downloads [540,1549] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225] | No connection · downloads still play [572,314]
  network ON
- shot 008-after-reconnect.jpg
  ui: 23:25 [964,978] | @America's Funniest Home Videos [79,1110] | 2025 TikTok Rewind 🔥 Most Viral Funny Videos of the Year [551,1119] | America's Funniest Home Videos · 2.2M views · 1 year ago [551,1198] | @Options [1007,1127] | @Best TikToks of 2025 So Far 😂 Funniest Viral Videos [540,1545] | 20:24 [964,1778] | @America's Funniest Home Videos [79,1910] | Best TikToks of 2025 So Far 😂 Funniest Viral Videos [551,1919] | America's Funniest Home Videos · 2.7M views · 1 year ago [551,1998] | @Options [1007,1927] | Shorts [592,2102] | @Who sang it better - NO BATIDÃO ✨#shorts #vocals #coverchal [229,2279] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225]
  (reconnect: no crash, 49s)

## warm_offline
- shot 009-online-home.jpg
  ui: 23:25 [964,978] | @America's Funniest Home Videos [79,1110] | 2025 TikTok Rewind 🔥 Most Viral Funny Videos of the Year [551,1119] | America's Funniest Home Videos · 2.2M views · 1 year ago [551,1198] | @Options [1007,1127] | @Best TikToks of 2025 So Far 😂 Funniest Viral Videos [540,1545] | 20:24 [964,1778] | @America's Funniest Home Videos [79,1910] | Best TikToks of 2025 So Far 😂 Funniest Viral Videos [551,1919] | America's Funniest Home Videos · 2.7M views · 1 year ago [551,1998] | @Options [1007,1927] | Shorts [592,2102] | @my talking tom 2 live #shorts #shortsfeed #shortslive #talk [229,2279] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225]
  network OFF
- shot 010-warm-offline-home.jpg
  ui: 23:25 [964,978] | @America's Funniest Home Videos [79,1110] | 2025 TikTok Rewind 🔥 Most Viral Funny Videos of the Year [551,1119] | America's Funniest Home Videos · 2.2M views · 1 year ago [551,1198] | @Options [1007,1127] | @Best TikToks of 2025 So Far 😂 Funniest Viral Videos [540,1545] | 20:24 [964,1778] | @America's Funniest Home Videos [79,1910] | Best TikToks of 2025 So Far 😂 Funniest Viral Videos [551,1919] | America's Funniest Home Videos · 2.7M views · 1 year ago [551,1998] | @Options [1007,1927] | @புருஷன் நிலைமை நெனைச்சா பாவமா இருக்கு🤣  Cooking Videos Trol [540,2250] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225] | No connection · downloads still play [572,314]
- shot 011-warm-offline-video.jpg
  ui: @2025 TikTok Rewind 🔥 Most Viral Funny Videos of the Year [540,727] | @புருஷன் நிலைமை நெனைச்சா பாவமா இருக்கு🤣  Cooking Videos Trol [540,2368] | @Video player: YouTube video [540,433] | @Minimize [100,212] | @Autoplay on [744,212] | @Cast. Disconnected [854,212] | @Settings [981,213] | @Previous [288,433] | @Play [540,414] | @Next [792,433] | 0:00 / 0:00 [134,622] | @Fullscreen [992,624] | 0.0 [540,698] | You're offline. Playback continues when you're back online. [540,420] | Retry [572,516] | YouTube video [171,788] | 2.4M views  2 days ago  more [237,851] | Subscribe [925,975] | @Like [90,1102] | @Dislike [210,1102] | Share [437,1102] | Download [717,1102] | Save [990,1102] | Comments [172,1243] | Comments unavailable [254,1321] | No connection · downloads still play [572,314]
- shot 012-warm-offline-after-back.jpg
  ui: 23:25 [964,978] | @America's Funniest Home Videos [79,1110] | 2025 TikTok Rewind 🔥 Most Viral Funny Videos of the Year [551,1119] | America's Funniest Home Videos · 2.2M views · 1 year ago [551,1198] | @Options [1007,1127] | @Best TikToks of 2025 So Far 😂 Funniest Viral Videos [540,1545] | 20:24 [964,1778] | @America's Funniest Home Videos [79,1910] | Best TikToks of 2025 So Far 😂 Funniest Viral Videos [367,1919] | America's Funniest Home Videos · 2.7M views · 1 year ago [367,1998] | @புருஷன் நிலைமை நெனைச்சா பாவமா இருக்கு🤣  Cooking Videos Trol [540,2250] | @Video window: tap to open, double-tap to resize [811,1962] | @Resize video window [620,2043] | @Play [625,1879] | @Close player [997,1879] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225] | No connection · downloads still play [572,314]
  network ON
- shot 013-video-after-reconnect.jpg
  ui: 23:25 [964,978] | @America's Funniest Home Videos [79,1110] | 2025 TikTok Rewind 🔥 Most Viral Funny Videos of the Year [551,1119] | America's Funniest Home Videos · 2.2M views · 1 year ago [551,1198] | @Options [1007,1127] | @Best TikToks of 2025 So Far 😂 Funniest Viral Videos [540,1545] | 20:24 [964,1778] | @America's Funniest Home Videos [79,1910] | Best TikToks of 2025 So Far 😂 Funniest Viral Videos [367,1919] | America's Funniest Home Videos · 2.7M views · 1 year ago [367,1998] | @புருஷன் நிலைமை நெனைச்சா பாவமா இருக்கு🤣  Cooking Videos Trol [540,2250] | @Video window: tap to open, double-tap to resize [811,1962] | @Resize video window [620,2043] | @Play [625,1879] | @Close player [997,1879] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225]
   ('NONE', 0.0, '')
  (warm_offline: no crash, 69s)

## drop_while_browsing
  network OFF
- shot 014-scroll-offline.jpg
  ui: @Today Trending [79,142] | 😱 அம்மாவை அங்க புடிச்சுதான் தூக்குவியா? 🤯 Wedding Atrocities [551,142] | Today Trending · 514.6K views · 7 months ago [475,288] | 20:24 [964,856] | @America's Funniest Home Videos [79,988] | Best TikToks of 2025 So Far 😂 Funniest Viral Videos [551,997] | America's Funniest Home Videos · 2.7M views · 1 year ago [551,1076] | @Options [1007,1005] | @Olivia Rodrigo - stupid song (Official Music Video) [540,1423] | 3:37 [973,1656] | @Olivia Rodrigo [79,1788] | Olivia Rodrigo - stupid song (Official Music Video) [551,1797] | Olivia Rodrigo · 54.7M views · 6 months ago [460,1876] | @Options [1007,1805] | @O.M - FA FA FA Official Video Song | Dhanush | Mammootty |  [540,2189] | 0.0 [541,392] | @Explore [105,212] | All [232,212] | Music [397,212] | Gaming [603,212] | News [805,212] | Sports [999,212] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225] | No connection · downloads still play [572,314]
- shot 015-chip-offline.jpg
  ui: You're offline [540,1222] | You're offline. Check your connection and try again. [540,1295] | Retry [540,1424] | Watch your downloads [540,1549] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225] | No connection · downloads still play [572,314]
  network ON
- shot 016-chip-online-again.jpg
  ui: @I Recreated Video Games in Real Life [540,68] | @MrBeast [45,216] | I Recreated Video Games in Real Life [544,197] | MrBeast · 67.2M views · 6 days ago [534,248] | 1:54:29 [951,856] | @CaseOh [79,988] | This Might Be The Best Christmas Horror Game… [551,997] | CaseOh · 3.3M views · 5 days ago [389,1076] | @Options [1007,1005] | @ROBLOX DONT SLIP… [540,1423] | 12:23 [964,1656] | @Techys [79,1788] | ROBLOX DONT SLIP… [351,1769] | Techys · 1.1M views · 9 days ago [384,1820] | @Options [1007,1805] | @I Think This Was The Scariest Game I’ve Ever Played… [540,2154] | Premium [295,218] | @Create [729,219] | @Notifications [855,219] | @Search [981,219] | @Explore [105,359] | All [232,359] | Music [397,359] | Gaming [603,359] | News [805,359] | Sports [999,359] | @Home [185,2225] | @Shorts [533,2225] | @Subscriptions [732,2225] | @You [931,2225]
  (drop_while_browsing: no crash, 87s)
