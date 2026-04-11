# android-mvvm-kit

Android MVVM architecture starter kit with Hilt dependency injection, ViewModel, LiveData/StateFlow, Room database, and Retrofit networking.

## Architecture
- **UI Layer**: Activity/Fragment, ViewModel, StateFlow/LiveData
- **Domain Layer**: UseCases, Repository Interfaces
- **Data Layer**: Repository Impl, Room DAO, Retrofit API, DataStore

## Features
- Hilt dependency injection
- ViewModel with StateFlow
- Room database with migrations
- Retrofit + OkHttp networking
- DataStore Preferences
- Navigation Component
- Coroutines + Flow

## Tech Stack
- Kotlin 1.9+
- Android API 26+ (8.0)
- Hilt 2.51
- Room 2.6
- Retrofit 2.11
- Navigation Component 2.7
- Coroutines + Flow

## Database Schema

```sql
-- Room entity: users
CREATE TABLE users (
  id         INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  uuid       TEXT NOT NULL UNIQUE,
  name       TEXT NOT NULL,
  email      TEXT NOT NULL UNIQUE,
  role       TEXT NOT NULL DEFAULT 'user',
  created_at INTEGER NOT NULL
);

-- Room entity: sessions
CREATE TABLE sessions (
  id            INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  user_id       INTEGER NOT NULL,
  access_token  TEXT NOT NULL,
  refresh_token TEXT NOT NULL,
  expires_at    INTEGER NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
```

## API Reference

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | /api/v1/auth/login | Login with credentials |
| POST | /api/v1/auth/refresh | Refresh token |
| GET  | /api/v1/users/me | Get current user |
| PUT  | /api/v1/users/me | Update profile |

## Quick Start
```bash
./init.sh
# Open in Android Studio
```
