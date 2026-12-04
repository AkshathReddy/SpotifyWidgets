 Spotify Widgets

Spotify Widgets is a lightweight Android home screen widget app that displays currently playing Spotify tracks with real-time media controls and dynamic color gradient backgrounds derived from album art.

 Features

The widget displays the active track name, artist, and album art. Media controls allow you to play, pause, and skip tracks. The background gradient automatically updates to match the color palette of the current song's cover art using the Android Palette API. It includes fallback mechanisms for OEM skins like OriginOS and ColorOS to ensure album art is reliably read from active notifications.

## Project Renaming

This project was originally named FrostedWidgets. The initial goal was to implement a frosted glass (glassmorphism) background effect. However, Android AppWidgets run out-of-process using RemoteViews, making real-time background blurring technically impractical due to performance bottlenecks, lag, and inconsistent support across custom Android launchers.

The design was updated to use dynamic album art gradients for a smoother, lightweight experience, and the project was renamed to Spotify Widgets to better describe what the app actually does.

How to Install

1. Open the project in Android Studio.
2. Build and run the app on your device.
3. Grant Notification Listener permissions when prompted.
4. Add the Spotify Widget to your home screen.
