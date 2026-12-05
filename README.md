<div align="center">
  <img src="https://raw.githubusercontent.com/SuperDex7/FeatureMe/main/react-feature/public/Jpgs/Asset%2012.jpg" alt="FeatureMe" width="800" />
  <br><br>
  <img src="https://raw.githubusercontent.com/SuperDex7/FeatureMe/main/react-feature/public/PNGs/Logo+Text%20Gradient.png" alt="FeatureMe Logo" width="200" />
  <br><br>
  <img src="https://img.shields.io/badge/Java-21-orange?style=for-the-badge&logo=openjdk" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-4.1-brightgreen?style=for-the-badge&logo=spring" alt="Spring Boot 4.1" />
  <img src="https://img.shields.io/badge/React-19-blue?style=for-the-badge&logo=react" alt="React 19" />
  <img src="https://img.shields.io/badge/Expo-SDK%2058-black?style=for-the-badge&logo=expo" alt="Expo SDK 58" />
  <img src="https://img.shields.io/badge/MongoDB-Atlas-green?style=for-the-badge&logo=mongodb" alt="MongoDB Atlas" />
  <img src="https://img.shields.io/badge/Docker-AWS%20EC2-2496ED?style=for-the-badge&logo=docker" alt="Docker on AWS EC2" />
</div>

<div align="center">
  <h3><a href="https://featureme.co/" target="_blank">featureme.co</a></h3>
  <p><strong>Find artists to make music with.</strong></p>
</div>

---

## What FeatureMe is

FeatureMe is where musicians find each other to make music. Producers, singers and rappers post beats, hooks, demos and songs. Others scroll the feed, hear something they like, download it, write their part and reach out in a DM. When the finished track is posted, everyone on it is credited, and a credit only appears once that artist approves it.

It runs as a website ([featureme.co](https://featureme.co)) and an iPhone app, both on the same backend.

## Features

**Finding collaborators**
- A feed of beats, loops, samples, acapellas, demos and songs, sorted by newest or most liked
- Discover: trending tracks, suggested artists, and search by genre and type
- Free downloads, so people can write to a beat before reaching out
- Up to 3 demos on a profile (6 with Plus) to show your sound

**Working together**
- Direct and group messages over WebSockets, with photos, audio files and stems
- Feature requests: tag artists on a post, and they only show as featured once they approve
- Profiles with your posts, the tracks you're featured on, your links and your demos

**Selling (website)**
- Creators sell licences for their posts: Basic, Premium and Stems leases, and Exclusive rights
- Payments and payouts through Stripe Connect; creators get 85% of the price
- The server makes the preview and the buyer's files from one master with ffmpeg
- Full details in [PAID_DOWNLOADS.md](PAID_DOWNLOADS.md)

**FeatureMe Plus**
- Monthly or yearly subscription: Stripe on the web, in-app purchase on iPhone
- MP3 and WAV uploads up to 90 MB, 6 demos, listener insights, Plus Spotlight, GIF profile picture and banner, profile links and the Plus badge

**Accounts and notifications**
- Email and password, Sign in with Apple, or Google
- Push notifications (Expo) for messages, feature requests, sales, comments, likes, follows and downloads, each with its own on/off switch
- Email codes for sign-up and password reset (Resend). Changing or resetting a password signs out other devices.

**Safety**
- Report any post, comment, profile or message, with a reason
- Block anyone: they can't message, follow, comment on, like or feature you, and you don't see their content
- An admin page for working through reports, removing content, and timing out or banning accounts
- Rate limits, length limits on posts, comments and messages, and HTTPS security headers

**Launch countdown**
- Before `LAUNCH_AT`, the website and app show a countdown. Only admins and early-access accounts can log in, and new sign-ups only reserve a username.
- At launch it opens on its own, with no app update. The admin page has a button to email everyone who reserved a username.

## How it's built

| Part | Built with |
|---|---|
| Backend | Spring Boot 4.1, Java 21, Spring Security with JWT, WebSockets (STOMP) |
| Database | MongoDB Atlas, with Redis for caching and rate limits |
| Files | AWS S3 for audio, images and chat files, with ffmpeg for previews |
| Website | React 19, Vite, React Router 7, TanStack Query |
| iPhone app | Expo SDK 58, React Native 0.88, Expo Router, expo-audio, expo-notifications, expo-iap |
| Payments | Stripe (subscriptions, and Connect for selling), Apple in-app purchase |
| Email | Resend |
| Hosting | Docker containers on AWS EC2 behind nginx, images in Amazon ECR, deployed by GitHub Actions |

```
FeatureMe/
├── FeatureMe/            Spring Boot backend (src/main, src/test)
├── react-feature/        Website (React + Vite)
├── FeatureMe-Mobile/     iPhone app (Expo)
├── docker/               nginx config and local certificates
├── scripts/              EC2, ECR and certificate scripts
├── .github/workflows/    Deploy to AWS
└── docker-compose.yml    Local setup with nginx, MongoDB and Redis
```

## Running it locally

You'll need Java 21, Node.js 20 or newer, and Docker if you want the full setup.

**Settings.** The backend reads its settings from `FeatureMe/src/main/resources/.env`. Copy `.env.example` in that folder to `.env` and fill it in. Every setting the backend reads, with its default, is in `application.properties` (each `${NAME:default}`). Leave out what you don't need: with `LAUNCH_AT` empty the site is open, and Stripe, Apple and push only need keys if you use them.

**Backend**
```bash
cd FeatureMe
./mvnw spring-boot:run        # http://localhost:8080
```

**Website**
```bash
cd react-feature
npm install
npm run dev                   # http://localhost:5173
```

**iPhone app**
```bash
cd FeatureMe-Mobile
npm install
npx expo start                # open in a development build on your iPhone
```

**Everything in Docker:** run `./setup-local.sh` (or `setup-local.ps1` on Windows). It walks you through an HTTP or HTTPS setup with `docker-compose`.

## Tests

```bash
cd FeatureMe
./mvnw test
```

The backend has over 370 JUnit 5 tests, using Mockito and no real database or outside services. They cover posts, selling and payouts, Stripe and Apple purchases, sign-in, moderation, blocking, push notifications, the launch countdown and security checks.

The website and app use ESLint: run `npx eslint .` in `react-feature` or `FeatureMe-Mobile`.

## Deploying

**Website and backend.** Every push to `main` builds the backend and website images, pushes them to Amazon ECR and restarts the containers on EC2. Pull requests only check that the images build; they never deploy. Settings come from the repository's Actions **secrets** (keys and passwords) and **variables**.

To redeploy without changing code, for example after changing a secret or `LAUNCH_AT`, go to **Actions → Deploy to AWS EC2 → Run workflow** on `main`.

**Launch time.** Set the `LAUNCH_AT` variable (e.g. `2026-12-14T18:00:00Z`) and redeploy. Early-access accounts go in the `EARLY_ACCESS_USER_IDS` secret and admins in `ADMIN_USER_IDS`, as comma-separated user IDs.

**iPhone app**
```bash
cd FeatureMe-Mobile
eas build --profile production --platform ios
eas submit --platform ios
```
Raise `version` in `app.json` for each App Store release and `buildNumber` for each upload. Keep `supportsTablet` on, because a version that's already approved supported iPad and the App Store won't let an update drop it.

---

<div align="center">
  <p><strong><a href="https://featureme.co/">featureme.co</a></strong>, made for musicians, by a musician.</p>
</div>
