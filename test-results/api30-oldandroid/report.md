# Run: oldandroid  device=sdk_gphone_x86_64 api=30 size=Physical size: 1080x2340

## new_build
Performing Streamed Install
Success
- shot 001-new-home.jpg
  ui: Couldn't load content [540,1226] | Something went wrong. Please try again. [540,1303] | Retry [540,1438] | Premium [310,239] | @Create [711,239] | @Notifications [843,239] | @Search [975,239] | @Explore [110,387] | All [243,387] | Music [418,387] | Gaming [636,387] | News [849,387] | Sports [1024,387] | @Home [185,2092] | @Shorts [534,2092] | @Subscriptions [732,2092] | @You [930,2092]
- shot 002-new-video.jpg
  ui: @Video player: YouTube video [540,450] | @Minimize [105,234] | @Autoplay on [727,234] | @Cast. Disconnected [843,234] | @Settings [975,234] | @Previous [276,450] | @Play [540,430] | @Next [804,450] | 0:00 / 0:00 [141,633] | @Fullscreen [986,633] | 0.0 [540,713] | Couldn't load this video. Tap Retry to try again. [540,436] | Retry [574,537] | YouTube video [178,807] | 2.4M views  2 days ago  more [252,874] | Subscribe [918,1004] | @Like [93,1136] | @Dislike [217,1136] | Share [453,1136] | Download [746,1136] | Save [1032,1136] | Comments [180,1284] | 5.3K [349,1284] | Ah.. The classic test video [396,1381] | @Mune Guardian of the Moon Full Movie [540,1777] | 1:25:29 [943,2006] | @A humble dude [82,2144] | Mune Guardian of the Moon Full Movie [528,2124] | A humble dude · 262K views · 6mo ago [451,2178] | @Options [1003,2161]
  12-23 10:54:04.420 E/MediaPlaybackService( 5466): Stream resolution failed for aqz-KE-bpKQ: No static method decode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String; in class Ljava/net/URLDecoder; or its super classes (declaration of 'java.net.URLDecoder' appears in /apex/com.android.art/javalib/core-oj.jar)
  12-23 10:54:04.420 E/MediaPlaybackService( 5466): java.lang.NoSuchMethodError: No static method decode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String; in class Ljava/net/URLDecoder; or its super classes (declaration of 'java.net.URLDecoder' appears in /apex/com.android.art/javalib/core-oj.jar)
  (new_build: no crash, 88s)

## previous_release
Performing Streamed Install
Success
- shot 003-v310-home.jpg
  ui: Couldn't load content [540,1226] | Something went wrong. Please try again. [540,1303] | Retry [540,1438] | Premium [310,239] | @Create [711,239] | @Notifications [843,239] | @Search [975,239] | @Explore [110,387] | All [243,387] | Music [418,387] | Gaming [636,387] | News [849,387] | Sports [1024,387] | @Home [185,2092] | @Shorts [534,2092] | @Subscriptions [732,2092] | @You [930,2092]
- shot 004-v310-video.jpg
  ui: @Video player: YouTube video [540,450] | @Minimize [105,234] | @Autoplay on [727,234] | @Cast. Disconnected [843,234] | @Settings [975,234] | @Previous [276,450] | @Play [540,430] | @Next [804,450] | 0:00 / 0:00 [141,633] | @Fullscreen [986,633] | 0.0 [540,713] | Couldn't load this video. Tap Retry to try again. [540,436] | Retry [574,537] | YouTube video [178,807] | 2.4M views  2 days ago  more [252,874] | Subscribe [918,1004] | @Like [93,1136] | @Dislike [217,1136] | Share [453,1136] | Download [746,1136] | Save [1032,1136] | Comments [180,1284] | 5.3K [349,1284] | Ah.. The classic test video [396,1381] | @How to make a Video Game - Godot Beginner Tutorial [540,1777] | 1:17:12 [943,2006] | @Brackeys [82,2144] | How to make a Video Game - Godot Beginner Tutorial [551,2151] | @Options [1003,2161]
  12-23 10:55:15.054 E/MediaPlaybackService( 6281): Stream resolution failed for aqz-KE-bpKQ: No static method decode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String; in class Ljava/net/URLDecoder; or its super classes (declaration of 'java.net.URLDecoder' appears in /apex/com.android.art/javalib/core-oj.jar)
  12-23 10:55:15.054 E/MediaPlaybackService( 6281): java.lang.NoSuchMethodError: No static method decode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String; in class Ljava/net/URLDecoder; or its super classes (declaration of 'java.net.URLDecoder' appears in /apex/com.android.art/javalib/core-oj.jar)
  (previous_release: no crash, 66s)
