# Overview

As a software engineer I wanted to learn native Android development with Kotlin and Jetpack Compose, and how a real app is layered: a local database, a repository, a ViewModel, and multiple screens connected with navigation.

Daily Chore is a daily routine and reward tracker for kids. A parent sets up chores (each worth points) and rewards (each with a point cost). The kid ticks off chores to earn points and spends them on rewards.

How to use it:
* **Sign in:** the parent signs in with their email and password. The app remembers the sign-in, so this is only needed once per device.
* **Parent tab (PIN protected):** the first time on a device, create a 4-digit PIN. Then:
  * add chores (name + points) and rewards (name + cost)
  * tap the pencil icon to edit one, or the bin icon to delete one
  * change the PIN, or sign out
  It locks again when you leave the tab. **Forgot PIN?** asks for the parent account password and resets only this device's PIN. No chores, rewards or points are deleted.
* **Today tab:** tap a chore to mark it done and earn its points; tap again to undo. Ticks reset each new day.
* **Rewards tab:** tap **Redeem** on a reward you can afford; the points are deducted and a message confirms it.

All data is saved in the cloud, so several phones signed in to the same parent account share the same chores, rewards and points. A change made on one phone shows up on the others straight away, with a short message saying what changed.

My purpose was to build a small but complete app that is useful at home, while practising Compose UI, state management, and persistent storage.

[Software Demo Video](https://youtu.be/-OkN6Alq4N8)

# Cloud Database

The app uses **Google Cloud Firestore**, a NoSQL document database from Firebase. Data is stored as documents (sets of fields) inside collections. The app talks to it through the Firebase Android SDK:

* **Firebase Authentication (email/password)** secures the data. The parent signs in once and stays signed in. There is no sign-up screen; the parent account is created in the Firebase console.
* **Security rules** (saved in `firestore.rules`) only allow the signed-in parent to read and write, and only inside their own `users/{uid}` folder.
* **Snapshot listeners** keep the screens live. When data changes on another device or in the Firebase console, the screen updates straight away and a message such as "⭐ Make bed was completed" is shown.
* **Offline support:** Firestore keeps a copy on the phone, so the app still works without internet. Changes are sent to the cloud when the connection comes back.

All data is stored under the signed-in parent's user ID:

```
users/{uid}/
├── chores/{choreId}         title (string), points (number)
├── rewards/{rewardId}       title (string), cost (number)
└── pointsEntries/{entryId}  choreId (string or null), description (string),
                             amount (number), date (string, "yyyy-MM-dd")
```

* **chores** and **rewards** use automatic document IDs.
* **pointsEntries** works like a bank statement. The points balance is the sum of all `amount` values.
  * **Completing a chore** adds a positive entry with the ID `{choreId}_{date}`. Because the ID is fixed for that chore and day, a double tap or a second device writes the same document again, so points can't be counted twice.
  * **Redeeming a reward** adds a negative entry with an automatic ID and `choreId` set to null.
  * **Deleting a chore** keeps its old entries, so points already earned stay.
* **Today's ticked chores** come from a query on `pointsEntries` where `date` equals today, so ticks reset each new day.

# Development Environment

* Android Studio, Android Emulator (API 37), Gradle 9.6 with Android Gradle Plugin 9.5.1
* Language: Kotlin 2.4.21
* Libraries:
  * **UI:** Jetpack Compose with Material 3, and the Nunito Google Font
  * **Navigation:** Navigation Compose 2.10.2 with Kotlin Serialization (type-safe routes)
  * **State:** Lifecycle ViewModel 2.11.0
  * **Cloud:** Firebase BoM 35.2.0, with Firebase Authentication and Cloud Firestore, and the Google services Gradle plugin 4.6.0
* Testing: JUnit, AndroidX Test / Espresso, Compose UI Test. The tests use an in-memory fake of the database, so they need no internet or sign-in.

To run the app with your own Firebase project:
1. Create a Firebase project and add an Android app with the package name `com.nicholasnixon.dailychore`.
2. Download `google-services.json` into the `app/` folder. It is not in this repository (it's listed in `.gitignore`).
3. Create a Cloud Firestore database in production mode.
4. In Authentication, enable **Email/Password** and add one user for the parent. Copy that user's UID.
5. Publish the rules from `firestore.rules`, replacing `PARENT_UID` with that UID.

# Useful Websites

* [Firebase: Add Firebase to your Android project](https://firebase.google.com/docs/android/setup)
* [Firebase: Get started with Cloud Firestore](https://firebase.google.com/docs/firestore/quickstart)
* [Firebase: Get realtime updates with Cloud Firestore](https://firebase.google.com/docs/firestore/query-data/listen)
* [Firebase: Authenticate with password-based accounts on Android](https://firebase.google.com/docs/auth/android/password-auth)
* [Android Developers: Migrate to built-in Kotlin (AGP 9)](https://developer.android.com/build/migrate-to-built-in-kotlin)
* [Android Developers: Create ViewModels with dependencies](https://developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-factories)
* [Android Developers: Navigation with Compose](https://developer.android.com/develop/ui/compose/navigation)
* [Android Developers: Type safety in Kotlin DSL and Navigation Compose](https://developer.android.com/guide/navigation/design/type-safety)
* [Android Developers: AndroidX Test releases](https://developer.android.com/jetpack/androidx/releases/test)

# Future Work

* Support multiple children on the same app, with a way to switch between them
* Add more selectable themes (green and blue is the current default)
* Let each child pick their own theme
* Confirm before deleting a chore or reward
* Show a points history (earned and spent)
* Fix the known limits:
  * Two phones redeeming at the same moment can spend more points than the child has. A Firestore transaction would fix this, but transactions need to be online.
  * Changes made while the app is in the background don't get a message when you come back. The screen is still up to date.
  * A removal from another phone that arrives at the same moment this phone is saving something may not show a message.
