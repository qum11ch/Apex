<p align="center">
  <img src="images/apex_rounded_icon.png" alt="Apex Logo" width="150"/>
</p>

# Apex — Formula 1 in your pocket

[Русский](README.md) | [English](README.en.md)

**Apex** is a free Android app (Java) with Formula 1 statistics: results, race schedule, standings, driver and team pages, home screen widgets, a neural-network qualifying prediction, and a prediction game with a player leaderboard.

Current version: **1.8** (`versionCode 15`). Seasons up to 2027 are supported.

## What's new in 1.8

- Android home screen widgets in light and dark themes: next race, drivers' standings, constructors' standings, favorite driver, favorite team and your predictions. Data is refreshed in the background
- Smart reminders for the start and end of sessions. The end-of-session notification arrives once the results are ready
- Weekend weather forecast: a weather card on the race screen and on the results pages
- Session breakdowns: gaps in the race, reasons for retirements, team points, teammate duels and the best team segments in qualifying
- Championship fight: places already decided, the first open fight and scenarios: tap a driver to see what they need at the next round
- Driver and team comparison
- Season and split awards, an awards collection by season, 2027 season styling
- Faster: standings, race, sprint and qualifying protocols are read from our own database first, archived seasons are available from 2021, and driver and team pages load faster
- 2027 season preparation: photos and line-ups of the previous season as a fallback, more robust predictions
- Rules and privacy: a prompt to accept the current terms of use and privacy policy, reporting a public profile, and a separate consent for publishing in the leaderboard
- In-app announcements and updates through RuStore

## Features

- Current and archived drivers' and constructors' standings
- Past and upcoming race weekends, race pages with circuit information, weather and results
- Breakdowns of races, sprints and qualifying
- Driver and team career statistics, driver and team comparison, saved favorite races, drivers and teams
- Neural-network qualifying results prediction
- Calculation of remaining championship contenders and scenarios for the title and for places
- Prediction game with a leaderboard, public profiles and awards
- Home screen widgets
- Reminders and push notifications about the start and end of sessions
- Light, dark and system theme, Russian and English interface

## Screenshots

<p align="center">
  <img src="images/showcase_1.png" width="200"/>
  <img src="images/schedule_page.png" width="200"/>
  <img src="images/standings_page.png" width="200"/>
  <img src="images/stats_page.png" width="200"/>
  <img src="images/race_page.png" width="200"/>
  <img src="images/prediction_page.png" width="200"/>
  <img src="images/awards_page.png" width="200"/>
  <img src="images/leaderboard_page.png" width="200"/>
  <img src="images/neuro_prediction.png" width="200"/>
  <img src="images/widgets.png" width="200"/>
  <img src="images/dark_theme.png" width="200"/>
</p>

## Architecture

- **Client (this repository):** the Android app written in Java. Widgets are refreshed in the background by WorkManager.
- **Backend:** Firebase Cloud Functions (answer submission, scoring, leaderboard, medals) and an admin panel for creating predictions and publishing results. These components live in private repositories and are not part of this one.
- **Data:** a hybrid scheme that prefers our own database. Standings, race, sprint and qualifying protocols, the schedule and line-ups are read from Firebase Realtime Database first; when data is missing, the [Jolpica](https://github.com/jolpica/jolpica-f1) API is queried, and the end of sessions for notifications is checked through [OpenF1](https://openf1.org). Weather comes from Open-Meteo. Firebase Authentication, Storage, Cloud Functions, Analytics and Crashlytics are also used.
- **Privacy:** the terms of use and the privacy policy are published in the `docs/` directory. App data is excluded from cloud backups, network traffic goes over HTTPS, and publishing in the leaderboard requires a separate consent.

Prediction results are published manually by an administrator according to the official FIA documents.

## Available in the store

<p align="center">
  <a href="https://www.rustore.ru/catalog/app/com.example.f1app">
    <img src="images/RuStore_logo.png" alt="RuStore" width="100"/>
  </a>
</p>

## Requirements

- Android 8.0 (API 26) or newer
- About 50 MB of free storage
- Internet connection to load up-to-date data (saved data is available offline)

## Build

1. Clone the repository:
   ```
   git clone https://github.com/qum11ch/Apex.git
   ```
2. Open the project in Android Studio.
3. Connect your own Firebase project and add `google-services.json`.
4. Create `secrets.properties` based on `secrets.defaults.properties`.
5. Build and run the app.

> The backend is closed-source, so features that depend on it (predictions, leaderboard, medals) will not work without your own implementation on the Firebase side.

## License

MIT License. See the [LICENSE](LICENSE) file.

## Contact

Author: [qum11ch](https://github.com/qum11ch) · Email: f1.app@mail.ru

## Disclaimer

This application is unofficial and is not associated in any way with the Formula 1 companies.  
F1, FORMULA ONE, FORMULA 1, FIA FORMULA ONE WORLD CHAMPIONSHIP, GRAND PRIX and related marks are trade marks of Formula One Licensing B.V.
