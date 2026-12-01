# 🎵 TuneCluster AI — On-Device Music Taste Clustering & Spotify Curator

An offline-first Android application built with **Kotlin** and **Jetpack Compose** that applies a custom **9-dimensional K-Means clustering engine** and semantic mood analysis to segment Spotify listening history and live top tracks into mood-based playlists.

## ✨ Key Features
- **Live Spotify Web API Integration (OAuth 2.0 PKCE):** Securely authenticates via Chrome Custom Tabs without exposing client secrets.
- **9-Dimensional AI Feature Vector & K-Means Engine:** Clusters tracks across play rank, popularity, explicitness, duration, and 5 semantic vibe dimensions (*Metal & Hard Rock*, *Classic Rock*, *Lo-Fi & Chill*, *Sad & Acoustic*, and *Fun & Upbeat*).
- **Interactive Real-Time Controls:** Dynamically adjust cluster density ($K = 2..6$) with instant centroid recalculation and filter tracks by mood chips.
- **One-Tap Spotify Playlist Export:** Creates private playlists directly in the user's Spotify library via `POST /v1/me/playlists` and `POST /v1/playlists/{id}/items`.
- **Offline JSON History Support:** Parses exported Spotify streaming history (`Streaming_History_Audio_*.json`) using Gson when offline.

## 🛠️ Tech Stack
- **Language & UI:** Kotlin, Jetpack Compose, Material 3 (Custom Cyber-Spotify Dark Theme)
- **Machine Learning & NLP:** Custom Euclidean K-Means Clustering, Multi-dimensional Semantic Vibe Vectorizer, Optional Gemini 2.5 Flash Curation
- **Networking & Auth:** OkHttp 4, Spotify Web API, OAuth 2.0 PKCE (`CustomTabsIntent`), Gson

## 🚀 Setup & Installation
1. Clone this repository:
   ```bash
   git clone [https://github.com/Ushnik1506/TuneCluster.git](https://github.com/Ushnik1506/TuneCluster.git)

2. Create an app on the Spotify Developer Dashboard and add tunecluster://callback as a Redirect URI.

3. Paste your Client ID into SpotifyApiManager.kt (CLIENT_ID).

4. Open the project in Android Studio, sync Gradle, and run on Android 8.0+ (API 26+).