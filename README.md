# android-mvvm-kit

A small Android app to start your own from: sign in, a profile that is also there without a network, change
it, sign out. Kotlin, Compose, Hilt, Room 3, Retrofit, DataStore.

Three screens are not much. The point is what lies under them, because every app with accounts needs it and
most of it only breaks in production: tokens that expire, answers that come too late, networks that lie.

<img src="docs/screens.png" width="800" alt="Login, profile, a refused change, and the login screen after the session was ended">

## Try it

Needs JDK 17 or newer, the Android SDK with platform 36 (`ANDROID_HOME` set) and an emulator. The repository
brings a server for development with it, so no backend is needed.

```bash
./gradlew :server:run            # stays open and shows every request
./gradlew :app:installDebug      # in a second terminal, with an emulator running
adb shell am start -n com.oakstack.mvvmkit/.MainActivity
```

Sign in with `mali@example.com` and `demo-password`. Then watch the server while you

- wait a minute and pull the profile down: the token has expired and is replaced on the way;
- stop the server and pull again: the profile stays, with a note;
- start it again, which makes it forget all sessions, and pull: the app goes to the login screen and says why.

On a phone, `adb reverse tcp:10240 tcp:10240` and `./gradlew :app:installDebug -PapiUrl=http://127.0.0.1:10240/`.

## Structure

```
:app      screens, view models, navigation      knows :domain
:data     Room, Retrofit, Keystore, DataStore   implements :domain
:domain   models, interfaces, use cases         plain Kotlin, no Android
:server   the API below, in memory              for development and tests only
```

The compiler guards the borders. `:data` keeps Room and Retrofit to itself, so a screen cannot run a query,
and everything in it except the qualifier for the server address is `internal`.

A new screen is a route in [MainActivity.kt](app/src/main/kotlin/com/oakstack/mvvmkit/MainActivity.kt), a view
model with one `StateFlow` and a composable. A use case is only written for rules that nothing else holds.

## The session

All of it is in [Session.kt](data/src/main/kotlin/com/oakstack/mvvmkit/data/Session.kt), about 150 lines. No
screen and no API method has to think of tokens; a method only takes the session it is called for, as a `@Tag`.

- **One refresh at a time.** Good servers accept a refresh token once and end the session when it comes again.
  Five requests that notice an expired token together ask for one new token, not for five.
- **Closing a screen does not sign out.** Its request is cancelled, the refresh it had started is not. The new
  token would otherwise be lost and the old one used up.
- **Only a clear no signs out.** 400 or 401 from the refresh ends the session. A timeout, a 503 or the login
  page of a hotel WiFi does not.
- **Late answers change nothing.** Each write names the session it belongs to. If that is gone, because the
  user has signed out or somebody else has signed in, no row is hit.
- **No request changes its owner.** A request that is repeated with a new token gets one of its own session or
  none. A change that Mali has sent does not end up in the account of Somchai, who signed in meanwhile.
- **No deadlock at five requests.** OkHttp runs five requests to one server at a time. If all of them wait for
  a new token, the request for it must not stand in the same queue; it has a client of its own.
- **Tokens are encrypted** with a key in the Android Keystore. When the key is gone or cannot be used any more,
  the user signs in again, with a new key.

When the session ends, for whatever reason, the whole back stack is replaced in one place.

## API

| Method | Path | Body | Answer |
|---|---|---|---|
| POST | /api/v1/auth/login | `email`, `password` | tokens, or 401 |
| POST | /api/v1/auth/refresh | `refresh_token` | new tokens, or 401 |
| GET | /api/v1/users/me | | `id`, `name`, `email`, `role`, `created_at` |
| PUT | /api/v1/users/me | `name`, `email` | the user, or 422 with `{"errors": {"email": "taken"}}` |

Tokens are `access_token`, `refresh_token` and `expires_in` in seconds. If your server speaks differently,
change [Api.kt](data/src/main/kotlin/com/oakstack/mvvmkit/data/Api.kt); nothing else sees its classes.

On the device there are two tables, `users` and `sessions`. A session refers to its user and goes with him.

## Tests

```bash
./gradlew test
```

The data layer runs with its real HTTP clients and database against the development server, which is strict
about used refresh tokens. The app runs as a whole in Robolectric, from the first sign-in to the end of the
session. Only the Keystore is replaced there. For the real one there is a test that needs a device:

```bash
./gradlew :data:connectedDebugAndroidTest
```

**Not done yet:** that test has only been compiled, and the app has not been started on an emulator or a phone.
The pictures above come from Robolectric.

## Limits

- There is no registration, no forgotten password and no request that tells the server about signing out. The
  API above has none of them.
- If the answer to a refresh is lost on the way, the app cannot know the new token, and a strict server ends
  the session. The user signs in again.
- One account at a time.
- A profile can only be changed with a network. Changes are not queued.
- Do not put `withTimeout` around a repository. If it runs out while Room 3.0.3 waits for a connection, Room
  blocks the database until the app is started again. Room 3.1 repairs this;
  [android-room-db](https://github.com/kasidit-wansudon/android-room-db) has a way around it.
- The first version of the database is the only one. For migrations see the same repository.
- Before you publish an app: set your own `applicationId` and package, `-PapiUrl` with HTTPS (release builds
  refuse plain HTTP), and signing. Shrinking with R8 is not set up.

## License

MIT, see [LICENSE](LICENSE).
