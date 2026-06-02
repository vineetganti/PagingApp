# 🎬 PagingApp — A Beginner's Deep Dive into Android Paging 3

A Java-based Android app that displays a **continuously scrollable grid of popular movies** fetched from [The Movie Database (TMDB)](https://www.themoviedb.org/) API. As you scroll, more movies load automatically — no "Next page" button, no waiting on a giant list to load all at once.

This README is written for someone who is new to Android development (or new to the Paging library). We'll walk through **every file, every line, and every concept** with analogies and diagrams, so by the end you understand not just *what* the code does, but *why* it's built this way.

---

## 📑 Table of Contents

1. [The Big Picture — What Does This App Do?](#1-the-big-picture--what-does-this-app-do)
2. [Core Concept: What Is the Paging Library?](#2-core-concept-what-is-the-paging-library)
3. [Architecture Overview](#3-architecture-overview)
4. [The Dependencies — Reading the `build.gradle.kts` Files](#4-the-dependencies--reading-the-buildgradlekts-files)
5. [The AndroidManifest — Telling Android About Your App](#5-the-androidmanifest--telling-android-about-your-app)
6. [XML Layouts — The Visual Skeletons](#6-xml-layouts--the-visual-skeletons)
7. [The Model Layer — `Movie` and `MovieResponse`](#7-the-model-layer--movie-and-movieresponse)
8. [The Utility Class — `Utils.java`](#8-the-utility-class--utilsjava)
9. [The API Client — Talking to TMDB](#9-the-api-client--talking-to-tmdb)
10. [Dependency Injection with Hilt — `MovieApp` and `AppModule`](#10-dependency-injection-with-hilt--movieapp-and-appmodule)
11. [The Paging Source — `MoviePagingSource`](#11-the-paging-source--moviepagingsource)
12. [The ViewModel — `MovieViewModel`](#12-the-viewmodel--movieviewmodel)
13. [The Adapters — `MoviesAdapter` and `MoviesLoadStateAdapter`](#13-the-adapters--moviesadapter-and-moviesloadstateadapter)
14. [Helper Classes — `MovieComparator` and `GridSpace`](#14-helper-classes--moviecomparator-and-gridspace)
15. [Tying It All Together — `MainActivity`](#15-tying-it-all-together--mainactivity)
16. [End-to-End Flow Diagram](#16-end-to-end-flow-diagram)
17. [Ideas for New Features](#17-ideas-for-new-features)

---

## 1. The Big Picture — What Does This App Do?

When you open the app:

1. It contacts TMDB's `movie/popular` endpoint and asks for **page 1** of popular movies (20 movies per page).
2. It displays those 20 movies as a 2-column grid of poster images, each with a rating badge.
3. As you scroll near the bottom, it **automatically** requests page 2, then page 3, and so on.
4. If the network fails, it shows an error with a **Retry** button at the bottom.

That last point is the magic the **Paging library** gives you. Without it, you'd have to write a lot of plumbing yourself: scroll listeners, "is page already loading?" flags, deduping data, recycling memory, handling configuration changes, etc.

---

## 2. Core Concept: What Is the Paging Library?

### The Analogy: Reading a Book vs. Reading a Library

Imagine you walk into a library and ask the librarian for "all books ever written about space."

- **Without Paging:** The librarian disappears for an hour, wheels in a truck containing 100,000 books, dumps them at your table, and walks away. You only read 10 of them, but your back hurts from the weight, and you couldn't even start until everything arrived.
- **With Paging:** The librarian hands you 20 books. As you finish the last few, she's *already* fetching the next 20 from the shelves. You never wait long, you never carry too much, and books you read 100 pages ago get quietly returned to the shelves to free up your table.

**Paging 3** is that smart librarian. It is an Android Jetpack library that lets you load and display **paginated** (i.e. chunked) data from a data source — be it a server, a local database, or both — into a `RecyclerView`.

### The Four Main Players in Paging 3

```
┌────────────────────┐      ┌─────────────────┐      ┌─────────────────────┐
│   PagingSource     │─────▶│      Pager      │─────▶│    PagingData       │
│ (Where data lives) │      │  (The factory)  │      │ (The stream to UI)  │
└────────────────────┘      └─────────────────┘      └─────────┬───────────┘
                                                                │
                                                                ▼
                                                  ┌──────────────────────────┐
                                                  │   PagingDataAdapter      │
                                                  │ (Feeds RecyclerView)     │
                                                  └──────────────────────────┘
```

1. **`PagingSource`** — *"How do I fetch one page?"* You write this. Given a page number, it returns a list of items.
2. **`Pager`** — *"How big are pages, how many to keep in memory?"* Configuration object.
3. **`PagingData`** — *"Here's a stream of pages, delivered as they arrive."* A reactive stream (Flowable/Flow) of the data.
4. **`PagingDataAdapter`** — *"I'll plug into a RecyclerView and render the stream."* You subclass this.

Keep this picture in your head — we'll meet each of these in code shortly.

---

## 3. Architecture Overview

This project follows a clean separation of concerns roughly inspired by MVVM (Model-View-ViewModel):

```
              ┌──────────────────────────────────────────────────┐
              │                  PRESENTATION                    │
              │  ┌─────────────────┐    ┌────────────────────┐   │
              │  │  MainActivity   │◀──▶│   MovieViewModel   │   │
              │  │  (the View)     │    │ (state holder)     │   │
              │  └────────┬────────┘    └─────────┬──────────┘   │
              │           │                       │              │
              │  ┌────────▼────────┐    ┌─────────▼──────────┐   │
              │  │ MoviesAdapter   │    │  Flowable<Paging-  │   │
              │  │ + LoadState     │    │     Data<Movie>>   │   │
              │  │   Adapter       │    └────────────────────┘   │
              │  └─────────────────┘                             │
              └──────────────────────────────────────────────────┘
                                       ▲
                                       │ asks for pages
                                       │
              ┌────────────────────────┴─────────────────────────┐
              │                     DATA                         │
              │  ┌─────────────────┐    ┌────────────────────┐   │
              │  │ MoviePagingSrc  │◀──▶│     APIClient      │   │
              │  └─────────────────┘    │   (Retrofit)       │   │
              │                         └─────────┬──────────┘   │
              └───────────────────────────────────┼──────────────┘
                                                  │
                                                  ▼
                                       ╔══════════════════╗
                                       ║   TMDB Server    ║
                                       ╚══════════════════╝
```

- **MainActivity** owns the UI.
- **MovieViewModel** exposes a `Flowable<PagingData<Movie>>` — basically a "live channel" the UI subscribes to.
- **MoviePagingSource** knows how to fetch one page from the network.
- **APIClient** is the Retrofit-based HTTP client.
- **Hilt** wires `RequestManager` (Glide) into the activity.

---

## 4. The Dependencies — Reading the `build.gradle.kts` Files

### 4.1 The project-level `build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.hilt) apply false
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
```

**Line-by-line:**

- `plugins { ... }` — Declares plugins available to the whole project but doesn't apply them here (`apply false`). Modules can pick them up.
- `alias(libs.plugins.android.application)` — A reference to the Android Application plugin defined in the version catalog (`libs.versions.toml`).
- `alias(libs.plugins.hilt)` — The Hilt plugin reference (for dependency injection).
- `tasks.register<Delete>("clean") { delete(...) }` — Registers a `clean` task that deletes the build folder. Running `./gradlew clean` wipes intermediate build artifacts.

Think of this top-level file as the **project's HR department** — it doesn't do work itself; it tells each module *what tools are on the shelf*.

### 4.2 The app-level `build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.android.application)
    id("dagger.hilt.android.plugin")
}
```

- The Android application plugin makes this module produce an APK.
- The Hilt plugin generates code at compile time that wires up dependency injection (we'll explain DI in section 10).

```kotlin
android {
    namespace = "com.vineetganti.pagingapp"
    compileSdk = 36
    buildFeatures {
        viewBinding = true
    }
    ...
}
```

- `namespace` — The package name; used for the `R` class and the generated `BuildConfig`.
- `compileSdk = 36` — Compile against Android SDK 36 (Android 16). Note: at the time of writing, SDK 36 is the latest; if you're following along on an older Android Studio you may need to bump this down to whatever's available.
- `viewBinding = true` — Enables **View Binding**. Instead of writing `findViewById(R.id.recyclerViewMovies)` everywhere, Android auto-generates a class called `ActivityMainBinding` that exposes every view in the layout as a typed field (e.g. `binding.recyclerViewMovies`). This is **the** modern way; no more `NullPointerException` from typos.

```kotlin
defaultConfig {
    applicationId = "com.vineetganti.pagingapp"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
}
```

- `applicationId` — The unique ID on the Play Store. Once published, never change it.
- `minSdk = 24` — Android 7.0 Nougat is the floor. Anything below won't install.
- `targetSdk = 36` — Tells Android "I was designed and tested against API 36". Affects runtime behavior compatibility shims.
- `versionCode`/`versionName` — Internal integer and user-visible string for app versions.

```kotlin
compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}
```

This module uses Java 11 syntax (lambdas, `var`, etc.).

```kotlin
dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
```

Standard AndroidX dependencies via version catalog:
- **appcompat** — `AppCompatActivity` and backward-compatible UI components.
- **material** — Google's Material Design components (cards, buttons, etc.).
- **activity** — `EdgeToEdge` and modern Activity APIs.
- **constraintlayout** — A flexible layout manager (used in `activity_main.xml`).

```kotlin
    // Retrofit
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.retrofit2:adapter-rxjava3:2.11.0")
```

- **Retrofit** — Square's HTTP client. You define a Java interface; Retrofit generates the implementation that does network I/O.
- **Gson** — Converts JSON ↔ Java objects.
- **converter-gson** — Glue that tells Retrofit to use Gson for `@Body`/response parsing.
- **adapter-rxjava3** — Lets Retrofit return `Single<T>` / `Observable<T>` instead of raw `Call<T>`. This is what enables `Single<MovieResponse>` in `APIClient`.

```kotlin
    // Paging
    implementation("androidx.paging:paging-runtime:3.3.2")
    implementation("androidx.paging:paging-rxjava3:3.3.2")
```

- **paging-runtime** — Core Paging 3 library (Pager, PagingData, PagingDataAdapter, etc.).
- **paging-rxjava3** — RxJava 3 bridge: `RxPagingSource`, `PagingRx.getFlowable(...)`, etc.

```kotlin
    // RxJava Android
    implementation("io.reactivex.rxjava3:rxandroid:3.0.2")
```

Adds the `AndroidSchedulers.mainThread()` scheduler so RxJava streams can deliver results back to the UI thread.

```kotlin
    // Dagger Hilt
    implementation("com.google.dagger:hilt-android:2.51.1")
    annotationProcessor("com.google.dagger:hilt-compiler:2.51.1")
```

- **hilt-android** — Runtime library.
- **hilt-compiler** — Annotation processor that *generates* the wiring code at compile time. Without this, your `@Inject` and `@AndroidEntryPoint` annotations do nothing.

```kotlin
    // Glide
    implementation("com.github.bumptech.glide:glide:4.14.2")
    annotationProcessor("com.github.bumptech.glide:compiler:4.14.2")
```

**Glide** — Image loading library. Hands it a URL, it downloads, caches, resizes, and sets the bitmap on your `ImageView`. Critical for image-heavy lists.

```kotlin
    //LifeCycle
    val lifecycle_version = "2.8.7"
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:${lifecycle_version}")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:${lifecycle_version}")
}
```

- **lifecycle-viewmodel-ktx** — Provides `viewModelScope` (a coroutine scope tied to the ViewModel's lifecycle). Paging uses this internally for caching.
- **lifecycle-livedata-ktx** — Not strictly used here (we use RxJava Flowable), but included for completeness.

> 💡 *Note: this is a Java project but it pulls in some `-ktx` (Kotlin extensions) libraries. That's fine — they expose Kotlin APIs that Java can also see, and the Paging library itself is written in Kotlin under the hood.*

---

## 5. The AndroidManifest — Telling Android About Your App

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android" ... >
    <uses-permission android:name="android.permission.INTERNET" />
```

Without this permission, every network call would throw `SecurityException`. The app needs internet to talk to TMDB.

```xml
    <application
        android:name=".MovieApp"
        ...
        android:theme="@style/Theme.PagingApp">
```

- `android:name=".MovieApp"` — **Crucial!** Tells Android to use our custom `MovieApp` class (which is annotated `@HiltAndroidApp`). Without this line, Hilt simply doesn't bootstrap and every injection fails.

```xml
        <activity
            android:name=".activity.MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

- This block declares `MainActivity` as the **launcher activity** — the screen that opens when the user taps the app icon.
- `exported="true"` is required because the launcher fires an external intent at this activity.

---

## 6. XML Layouts — The Visual Skeletons

### 6.1 `activity_main.xml` — The Screen Container

```xml
<androidx.constraintlayout.widget.ConstraintLayout ...>
    <androidx.recyclerview.widget.RecyclerView
        android:id="@+id/recyclerViewMovies"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        app:layout_constraintBottom_toBottomOf="parent"
        app:layout_constraintEnd_toEndOf="parent"
        app:layout_constraintStart_toStartOf="parent"
        app:layout_constraintTop_toTopOf="parent" />
</androidx.constraintlayout.widget.ConstraintLayout>
```

A `ConstraintLayout` is like a pinboard — children get anchored to the edges of the board (or to each other).

- `RecyclerView` is the workhorse that displays a scrollable list/grid of items.
- `height="0dp"` combined with `constraintTop_toTopOf="parent"` and `constraintBottom_toBottomOf="parent"` means "fill all vertical space between the top and bottom of the parent". `0dp` in ConstraintLayout means *"match constraints"*, not "zero".

### 6.2 `single_movie_item.xml` — One Grid Cell

```xml
<androidx.cardview.widget.CardView ...
    app:cardCornerRadius="4dp"
    app:cardElevation="4dp">
```

`CardView` gives you rounded corners and a drop shadow — the classic "card" look.

```xml
    <ImageView
        android:layout_width="100dp"
        android:layout_height="100dp"
        android:layout_gravity="center"
        android:scaleType="fitCenter"
        android:src="@drawable/ic_image" />
```

A placeholder image centered in the card. This shows up *behind* the actual poster while Glide is downloading.

```xml
    <ImageView
        android:id="@+id/imageViewMovie"
        android:layout_width="match_parent"
        android:layout_height="280dp" />
```

The actual poster `ImageView`. Glide will populate this with the downloaded movie poster bitmap.

```xml
    <TextView
        android:id="@+id/textViewRating"
        ...
        android:layout_gravity="end|bottom"
        android:background="#DD03DAC6"
        ... />
```

The rating badge — a small text view pinned to the bottom-right of the card with a translucent teal background.

```
┌────────────────────────┐
│                        │
│                        │
│      ┌───────┐         │  ← placeholder centered
│      │ ic_   │         │     (covered by poster
│      │ image │         │      once loaded)
│      └───────┘         │
│                        │
│                        │
│                  ╔═══╗ │
│                  ║7.5║ │  ← rating badge (bottom-right)
└──────────────────╚═══╝─┘
```

### 6.3 `load_state_item.xml` — The Footer

```xml
<LinearLayout ...>
    <ProgressBar android:id="@+id/progressBar" ... />
    <TextView    android:id="@+id/errorMsg"   ... />
    <Button      android:id="@+id/retryButton" android:text="Retry" />
</LinearLayout>
```

A vertical `LinearLayout` with three children. At any time only one is visible:

- **`ProgressBar`** — spinning while fetching the next page.
- **`errorMsg` TextView** — shown when a page fetch fails.
- **`retryButton` Button** — shown alongside the error message so the user can try again.

The `MoviesLoadStateAdapter` toggles their visibility based on the current load state.

### 6.4 `ic_image.xml` — A Vector Drawable

This is a simple vector graphic (a generic "image" icon) used as the placeholder/error drawable in Glide. Vector drawables scale to any size without pixelation.

---

## 7. The Model Layer — `Movie` and `MovieResponse`

These classes mirror the JSON shape returned by TMDB. When you GET `https://api.themoviedb.org/3/movie/popular?api_key=...&page=1`, the response looks like:

```json
{
  "page": 1,
  "results": [
    { "id": 1184918, "poster_path": "/abc.jpg", "vote_average": "7.5", ... },
    { "id": 1100782, "poster_path": "/xyz.jpg", "vote_average": "8.1", ... }
  ],
  "total_results": 9980,
  "total_pages": 499
}
```

Gson will look at the JSON and use `@SerializedName` annotations to map JSON keys to Java fields.

### 7.1 `Movie.java`

```java
public class Movie {

    @SerializedName("id")
    @Expose
    private int id;

    @SerializedName("poster_path")
    @Expose
    private String posterPath;

    @SerializedName("vote_average")
    @Expose
    private String voteAverage;
```

- `@SerializedName("poster_path")` — tells Gson "in JSON this field is called `poster_path`, but in Java I want it as `posterPath` (camelCase)."
- `@Expose` — only relevant if Gson is configured with `excludeFieldsWithoutExposeAnnotation`. It's harmless here.

```java
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    // ... other getters/setters omitted ...
```

Standard JavaBean accessors. Gson can populate via reflection without setters, but having them is conventional.

```java
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Movie movie = (Movie) o;
        return id == movie.id
            && Objects.equals(posterPath, movie.posterPath)
            && Objects.equals(voteAverage, movie.voteAverage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, posterPath, voteAverage);
    }
}
```

`equals()` and `hashCode()` are overridden so two `Movie` objects with identical content are considered equal. This matters for **DiffUtil** in the adapter — see `MovieComparator` in section 14.

### 7.2 `MovieResponse.java`

```java
public class MovieResponse {
    @SerializedName("page")         private int page;
    @SerializedName("results")      private List<Movie> movies = null;
    @SerializedName("total_results")private int totalResults;
    @SerializedName("total_pages")  private int totalPages;
    // ... getters/setters ...
}
```

A wrapper that mirrors the top-level JSON object. The `movies` field is what we actually care about (the `results` array).

```
        TMDB JSON Response             ───▶            Java objects
        ┌─────────────────┐                          ┌──────────────────┐
        │ page: 1         │                          │ MovieResponse    │
        │ total_pages: 499│                          │  ├─ page=1       │
        │ results: [ ... ]│ ─── Gson parses ───▶     │  ├─ totalPages=499│
        └─────────────────┘                          │  └─ movies=[...] │
                                                     │       │           │
                                                     │       ▼           │
                                                     │   List<Movie>     │
                                                     └──────────────────┘
```

---

## 8. The Utility Class — `Utils.java`

```java
public class Utils {
    public static String API_KEY = "65832abea3bd2094af71f0a31d445aab";
    public static String BASE_URL = "https://api.themoviedb.org/3/";
}
```

Just two constants:
- **`API_KEY`** — your personal TMDB key. **In production, do not commit API keys to source control.** Store them in `local.properties` or `BuildConfig` fields instead. (See "Ideas for new features" at the end.)
- **`BASE_URL`** — the root of every TMDB endpoint. Note the trailing slash; Retrofit requires it.

---

## 9. The API Client — Talking to TMDB

### 9.1 `APIClient.java`

This file does two things:
1. Declares an **interface** describing the HTTP endpoint.
2. Builds and caches a **Retrofit instance** that implements the interface.

```java
public class APIClient {
    static APIInterface apiInterface;

    public static APIInterface getAPIInterface(){
        if(apiInterface == null){
            OkHttpClient.Builder client = new OkHttpClient.Builder();
            client.addInterceptor(chain -> {
                Request original = chain.request();
                HttpUrl originalHttpUrl = original.url();
                HttpUrl url = originalHttpUrl.newBuilder()
                        .addQueryParameter("api_key", API_KEY)
                        .build();
                Request.Builder requestBuilder = original.newBuilder().url(url);
                Request request = requestBuilder.build();
                return chain.proceed(request);
            });
```

**What's an Interceptor?** Think of OkHttp's request chain as a Roman aqueduct: requests flow from your code → through several intermediate stops → to the network. Interceptors are guards stationed along the aqueduct who can inspect and modify the water (request) before it flows on. This particular interceptor's job is to **automatically append `?api_key=...` to every outgoing URL**, so you never have to remember it in each call.

```java
            Retrofit retrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(client.build())
                    .addConverterFactory(GsonConverterFactory.create())
                    .addCallAdapterFactory(RxJava3CallAdapterFactory.create())
                    .build();
            apiInterface = retrofit.create(APIInterface.class);
        }
        return apiInterface;
    }
```

- `baseUrl(BASE_URL)` — root URL.
- `client(...)` — use our customized OkHttp client (with the interceptor).
- `GsonConverterFactory` — auto-convert response JSON ↔ `Movie`/`MovieResponse`.
- `RxJava3CallAdapterFactory` — let interface methods return `Single<T>` instead of `Call<T>`.
- `retrofit.create(APIInterface.class)` — Retrofit generates the implementation at runtime using a `Proxy`.

```java
    public interface APIInterface{
        @GET("movie/popular")
        Single<MovieResponse> getMoviesByPage(@Query("page") int page);
    }
}
```

- `@GET("movie/popular")` — HTTP GET to `BASE_URL + "movie/popular"`.
- `@Query("page") int page` — appends `?page=<value>` to the URL.
- Returns `Single<MovieResponse>` — an RxJava stream that emits exactly one value (the response) or an error.

> 💡 **Why `Single` instead of `Call`?** A `Call<T>` is one-shot and procedural. A `Single<T>` is reactive — you can chain `.map()`, `.subscribeOn(Schedulers.io())`, handle errors with `.onErrorReturn()`, etc. The Paging library plays beautifully with RxJava.

### 9.2 A Visual: The Anatomy of an HTTP Request in This App

```
   ┌─────────────────────┐
   │ APIClient.getAPI    │
   │   Interface()       │
   │   .getMoviesByPage(2)│
   └──────────┬──────────┘
              │
              ▼
   ┌─────────────────────────────────────────┐
   │   Retrofit-generated implementation     │
   │   builds Request:                       │
   │     GET https://api.themoviedb.org/3/   │
   │         movie/popular?page=2            │
   └──────────┬──────────────────────────────┘
              │
              ▼
   ┌─────────────────────────────────────────┐
   │   OkHttp Interceptor adds api_key:      │
   │     GET .../movie/popular?              │
   │             page=2&api_key=65832...     │
   └──────────┬──────────────────────────────┘
              │
              ▼ network
   ╔══════════════════╗
   ║    TMDB server   ║  ──▶ JSON response
   ╚══════════════════╝
              │
              ▼
   ┌─────────────────────────────────────────┐
   │   Gson parses JSON ──▶ MovieResponse    │
   └──────────┬──────────────────────────────┘
              │
              ▼
       Single<MovieResponse>  (emitted to subscriber)
```

---

## 10. Dependency Injection with Hilt — `MovieApp` and `AppModule`

### 10.1 What is Dependency Injection?

**The IKEA analogy.** Without DI, every class manually goes to the warehouse (constructor) and grabs its own raw materials. With DI, the materials are *delivered* to the class — it just declares "I need a Hammer" and someone else figures out where the hammer comes from.

In code:

```java
// WITHOUT DI — tight coupling
class MainActivity {
    RequestManager glide;
    MainActivity() {
        this.glide = Glide.with(this).applyDefaultRequestOptions(...);
        // Now MainActivity knows how to build a RequestManager. Ugh.
    }
}

// WITH DI (Hilt) — MainActivity just asks for it
class MainActivity {
    @Inject RequestManager glide;
    // Hilt provides it. MainActivity never builds it.
}
```

Hilt is built on **Dagger** and generates the boilerplate at compile time.

### 10.2 `MovieApp.java`

```java
@HiltAndroidApp
public class MovieApp extends Application {
}
```

That's it. Two important pieces:

1. It extends `Application`. Android starts this once when the app launches — before any Activity.
2. `@HiltAndroidApp` — triggers Hilt's code generation. This generates the *root* injector for the app. Every other Hilt entry point hangs off this one.

Remember: this is registered in `AndroidManifest.xml` via `android:name=".MovieApp"`.

### 10.3 `AppModule.java`

```java
@Module
@InstallIn(SingletonComponent.class)
public class AppModule {
    @Provides
    @Singleton
    public RequestManager getGlide(@ApplicationContext Context context){
        return Glide.with(context)
                .applyDefaultRequestOptions(new RequestOptions()
                        .error(R.drawable.ic_image)
                        .placeholder(R.drawable.ic_image));
    }
}
```

- `@Module` — "This class teaches Hilt how to create some objects."
- `@InstallIn(SingletonComponent.class)` — "Install these recipes in the app-wide (singleton) container."
- `@Provides` — "Here's a *method* that creates a `RequestManager`."
- `@Singleton` — "Only ever create one instance of this for the whole app's lifetime."
- `@ApplicationContext Context context` — "Hilt, give me the Application Context."

The method creates a Glide `RequestManager` configured with `ic_image` as both the **placeholder** (shown while loading) and **error** (shown if loading fails) drawable.

In `MainActivity` this manager is requested with:

```java
@Inject
RequestManager requestManager;
```

Combined with `@AndroidEntryPoint` on the Activity, Hilt finds this annotation and injects the field automatically *before* `onCreate()` runs.

```
   @HiltAndroidApp ──┐
                    │  bootstraps
                    ▼
            SingletonComponent ── @InstallIn(SingletonComponent.class)
                    │              creates RequestManager via @Provides
                    ▼
            @AndroidEntryPoint MainActivity
                    │
                    │ Hilt injects ↓
                    ▼
            @Inject RequestManager requestManager;  ← ready to use!
```

---

## 11. The Paging Source — `MoviePagingSource`

This is the heart of pagination. It tells the Paging library **how to fetch one page**.

```java
public class MoviePagingSource extends RxPagingSource<Integer, Movie> {
```

The generic parameters mean:
- `Integer` — the **key** type. Pages are identified by an `Integer` (page number 1, 2, 3 …).
- `Movie` — the **value** type. We're loading `Movie` objects.

We use `RxPagingSource` (instead of plain `PagingSource`) so we can return RxJava `Single`s.

```java
    @Nullable
    @Override
    public Integer getRefreshKey(@NonNull PagingState<Integer, Movie> pagingState) {
        return null;
    }
```

`getRefreshKey` is called when the user **pulls to refresh** or when invalidation occurs. It should return the key (page number) to reload around. Returning `null` means "start over from the default page (1)" — fine for a simple app.

```java
    @NonNull
    @Override
    public Single<LoadResult<Integer, Movie>> loadSingle(@NonNull LoadParams<Integer> loadParams) {
        try {
            int page = loadParams.getKey() != null ? loadParams.getKey() : 1;
```

`loadSingle` is the main entry point. The Paging library calls this whenever it needs a new page.

- `loadParams.getKey()` — the page number to load. On the very first call it's `null`, so we default to `1`.

```java
            return APIClient.getAPIInterface()
                    .getMoviesByPage(page)
                    .subscribeOn(Schedulers.io())
                    .map(MovieResponse::getMovies)
                    .map(movies -> toLoadResult(movies, page))
                    .onErrorReturn(LoadResult.Error::new);
```

Reading the Rx chain top-to-bottom:

1. `getMoviesByPage(page)` — make the network call. Returns `Single<MovieResponse>`.
2. `.subscribeOn(Schedulers.io())` — run the network call on the I/O thread pool (never block the UI thread!).
3. `.map(MovieResponse::getMovies)` — unwrap the response; we now have `Single<List<Movie>>`.
4. `.map(movies -> toLoadResult(movies, page))` — wrap the list into a `LoadResult.Page`.
5. `.onErrorReturn(LoadResult.Error::new)` — if anything throws, emit a `LoadResult.Error` instead.

```java
        } catch (Exception e) {
            return Single.just(new LoadResult.Error(e));
        }
    }

    private LoadResult<Integer, Movie> toLoadResult(List<Movie> movies, int page){
        return new LoadResult.Page(movies, page == 1 ? null : page - 1, page + 1);
    }
}
```

`LoadResult.Page` has three pieces:
- The list of items just loaded.
- The **previous** key (`null` if this is the first page — there is no "page 0").
- The **next** key (`page + 1`).

The Paging library uses these to know when to ask for more (`nextKey`) or to allow scrolling back (`prevKey`).

```
   Pager wants page 3?
        │
        ▼
   ┌─────────────────────────────┐
   │ loadSingle(LoadParams{key=3})│
   └────────────┬────────────────┘
                │
   APIClient.getMoviesByPage(3)
                │
                ▼
        TMDB returns 20 movies
                │
                ▼
   ┌─────────────────────────────────────────┐
   │  LoadResult.Page {                       │
   │     data: [Movie, Movie, ..., Movie(20)],│
   │     prevKey: 2,                          │
   │     nextKey: 4                           │
   │  }                                       │
   └─────────────────────────────────────────┘
```

---

## 12. The ViewModel — `MovieViewModel`

A **ViewModel** is a state holder that **survives configuration changes** (rotating the device, switching to dark mode, etc.). Without it, your data would be re-fetched on every rotation.

```java
public class MovieViewModel extends ViewModel {

    public Flowable<PagingData<Movie>> moviePagingDataFlowable;

    public MovieViewModel() {
        init();
    }
```

The single public field is a **Flowable stream** of `PagingData<Movie>`. The UI subscribes to this stream and re-renders whenever new data arrives.

```java
    private void init() {
        Pager<Integer, Movie> pager = new Pager(
                new PagingConfig(
                        20,        // pageSize
                        20,        // prefetchDistance
                        false,     // enablePlaceholders
                        20,        // initialLoadSize
                        20 * 499   // maxSize
                ),
                MoviePagingSource::new);
```

This is where the magic configuration lives. Let's decode every number:

| Param               | Value     | Meaning |
|---------------------|-----------|---------|
| `pageSize`          | 20        | Each network call loads 20 movies (matches TMDB's default). |
| `prefetchDistance`  | 20        | Start fetching the next page when the user is within 20 items of the bottom. |
| `enablePlaceholders`| false     | Don't show ghost/empty cells for unloaded items. The list grows as data arrives. |
| `initialLoadSize`   | 20        | On the first load, fetch one page. |
| `maxSize`           | 20 * 499  | Keep at most ~9,980 items in memory before dropping pages far from the visible range. TMDB's `total_pages` is 499. |

The second argument is a **factory** for the `PagingSource`: `MoviePagingSource::new`. The Pager will call `new MoviePagingSource()` whenever it needs a fresh data source (e.g. after invalidation).

```java
        moviePagingDataFlowable = PagingRx.getFlowable(pager);
        CoroutineScope coroutineScope = ViewModelKt.getViewModelScope(this);
        moviePagingDataFlowable = PagingRx.cachedIn(moviePagingDataFlowable, coroutineScope);
    }
}
```

- `PagingRx.getFlowable(pager)` — bridges the Pager to RxJava as a `Flowable<PagingData<Movie>>`.
- `ViewModelKt.getViewModelScope(this)` — a `CoroutineScope` that lives as long as this ViewModel.
- `PagingRx.cachedIn(stream, scope)` — **caches** the stream within the ViewModel's lifetime, so config changes (rotation) don't trigger a re-fetch. The cached data is shared across all collectors of the stream.

> ⚠️ **A small note:** the project mixes RxJava and Kotlin coroutines. Paging is internally coroutine-based, and `cachedIn` requires a `CoroutineScope`. This is normal and works fine — the `lifecycle-viewmodel-ktx` dependency provides `ViewModelKt.getViewModelScope()` even in Java code.

---

## 13. The Adapters — `MoviesAdapter` and `MoviesLoadStateAdapter`

### 13.1 `MoviesAdapter.java`

```java
public class MoviesAdapter extends PagingDataAdapter<Movie, MoviesAdapter.MovieViewHolder> {
    public static final int LOADING_ITEM = 0;
    public static final int MOVIE_ITEM = 1;
    RequestManager glide;

    public MoviesAdapter(@NonNull DiffUtil.ItemCallback<Movie> diffCallback, RequestManager glide) {
        super(diffCallback);
        this.glide = glide;
    }
```

`PagingDataAdapter` is a specialized `RecyclerView.Adapter` for paged data. You don't write `getItemCount()` or `onItemMoved()` — it figures it out from the `PagingData` stream and the `DiffUtil.ItemCallback`.

- The `DiffUtil.ItemCallback` (we pass `MovieComparator`) tells the adapter how to compare items, enabling efficient updates.
- The `RequestManager` (Glide) is injected so it doesn't need to be created here.

```java
    @NonNull
    @Override
    public MovieViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new MovieViewHolder(SingleMovieItemBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false
        ));
    }
```

Standard ViewHolder creation. `SingleMovieItemBinding` is auto-generated from `single_movie_item.xml` thanks to View Binding being on.

```java
    @Override
    public int getItemViewType(int position) {
        return MOVIE_ITEM;
    }
```

Returns the type for the given position. Only one type here (`MOVIE_ITEM`). The `LOADING_ITEM` constant is declared but unused — the load-state UI is delegated to `MoviesLoadStateAdapter`.

```java
    @Override
    public void onBindViewHolder(@NonNull MovieViewHolder holder, int position) {
        Movie currentMovie = getItem(position);

        if (currentMovie != null) {
            glide.load("https://image.tmdb.org/t/p/w500" + currentMovie.getPosterPath())
                    .into(holder.movieItemBinding.imageViewMovie);

            holder.movieItemBinding.textViewRating.setText(currentMovie.getVoteAverage());
        }
    }
```

The bind step:

1. `getItem(position)` — returns the movie at that position from `PagingData`. May be `null` if placeholders are enabled and the item isn't loaded yet (we disabled placeholders, so this is rarely null, but the check is defensive).
2. Build the full poster URL: `"https://image.tmdb.org/t/p/w500"` + `posterPath`. TMDB returns paths like `/abc123.jpg`; you must prepend the image base + a size (`w500` = 500-pixel-wide poster).
3. Glide downloads, caches, and sets the bitmap into `imageViewMovie`.
4. The rating string is set on `textViewRating`.

```java
    public class MovieViewHolder extends RecyclerView.ViewHolder {
        SingleMovieItemBinding movieItemBinding;
        public MovieViewHolder(@NonNull SingleMovieItemBinding movieItemBinding) {
            super(movieItemBinding.getRoot());
            this.movieItemBinding = movieItemBinding;
        }
    }
}
```

A vanilla ViewHolder. Holds a reference to the binding so `onBindViewHolder` can quickly access views.

### 13.2 `MoviesLoadStateAdapter.java`

This is a **separate adapter** that just renders the footer (progress / error / retry).

```java
public class MoviesLoadStateAdapter extends LoadStateAdapter<MoviesLoadStateAdapter.LoadStateViewHolder> {

    private View.OnClickListener mRetryCallback;
    public MoviesLoadStateAdapter(View.OnClickListener retryCallback) {
        this.mRetryCallback = retryCallback;
    }
```

`LoadStateAdapter` is a Paging-provided base class that displays exactly one item — the load state.

The constructor takes a retry callback so when the user taps **Retry**, it can call back into the main adapter (`moviesAdapter.retry()`).

```java
    @Override
    public void onBindViewHolder(@NonNull LoadStateViewHolder loadStateViewHolder, @NonNull LoadState loadState) {
        loadStateViewHolder.bind(loadState);
    }

    @NonNull
    @Override
    public LoadStateViewHolder onCreateViewHolder(@NonNull ViewGroup parent, @NonNull LoadState loadState) {
        return new LoadStateViewHolder(parent, mRetryCallback);
    }
```

Note these methods take a `LoadState` parameter (not just a `position`). `LoadState` is one of:

- `LoadState.Loading` — fetch in progress.
- `LoadState.Error` — fetch failed.
- `LoadState.NotLoading` — idle. (When `endOfPaginationReached = true`, the adapter is hidden entirely.)

```java
    public static class LoadStateViewHolder extends RecyclerView.ViewHolder {
        private ProgressBar mProgressBar;
        private TextView mErrorMsg;
        private Button mRetry;

        public LoadStateViewHolder(@NonNull ViewGroup parent,
                                   @NonNull View.OnClickListener retryCallBack) {
            super(LayoutInflater.from(parent.getContext()).inflate(
                    R.layout.load_state_item, parent, false));
            LoadStateItemBinding binding = LoadStateItemBinding.bind(itemView);
            mProgressBar = binding.progressBar;
            mErrorMsg = binding.errorMsg;
            mRetry = binding.retryButton;
            mRetry.setOnClickListener(retryCallBack);
        }
```

Inflates `load_state_item.xml`, binds the three views, wires the retry button to the callback.

```java
        public void bind(LoadState loadState) {
            if (loadState instanceof LoadState.Error) {
                LoadState.Error loadStateError = (LoadState.Error) loadState;
                mErrorMsg.setText(loadStateError.getError().getLocalizedMessage());
            }
            mProgressBar.setVisibility(loadState instanceof LoadState.Loading ? View.VISIBLE : View.GONE);
            mRetry.setVisibility(loadState instanceof LoadState.Error ? View.VISIBLE : View.GONE);
            mErrorMsg.setVisibility(loadState instanceof LoadState.Error ? View.VISIBLE : View.GONE);
        }
    }
}
```

Show/hide views based on the state:

```
LoadState.Loading   →  [ Spinner shown ]
LoadState.Error     →  [ Error message + Retry button shown ]
LoadState.NotLoading→  [ Nothing shown (adapter hides itself) ]
```

---

## 14. Helper Classes — `MovieComparator` and `GridSpace`

### 14.1 `MovieComparator.java`

```java
public class MovieComparator extends DiffUtil.ItemCallback<Movie> {
    @Override
    public boolean areItemsTheSame(@NonNull Movie oldItem, @NonNull Movie newItem) {
        return oldItem.getId() == newItem.getId();
    }

    @Override
    public boolean areContentsTheSame(@NonNull Movie oldItem, @NonNull Movie newItem) {
        return oldItem.getId() == newItem.getId();
    }
}
```

DiffUtil is RecyclerView's mechanism for **efficient updates**. Instead of redrawing the whole list when data changes, it computes the minimum set of inserts/removes/moves.

- `areItemsTheSame()` — same identity (typically same primary key)?
- `areContentsTheSame()` — same data displayed?

> 💡 *Notice* `areContentsTheSame` *only checks the id, not* `posterPath` *or* `voteAverage`. *If a movie's rating changes server-side, the UI won't update for it. A more correct implementation would use* `oldItem.equals(newItem)` *(since we already overrode* `equals`*).*

### 14.2 `GridSpace.java`

This is an `ItemDecoration` that adds spacing around grid cells.

```java
public class GridSpace extends RecyclerView.ItemDecoration {
    private int spanCount;     // number of columns (2)
    private int spacing;       // spacing in px (20)
    private boolean includeEdge;

    public GridSpace(int spanCount, int spacing, boolean includeEdge) {
        this.spanCount = spanCount;
        this.spacing = spacing;
        this.includeEdge = includeEdge;
    }
```

Configuration set in the constructor. In `MainActivity` we pass `(2, 20, true)`.

```java
    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                               @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        int position = parent.getChildAdapterPosition(view);
        int column = position % spanCount;
```

For each item, calculate which column it's in (0 or 1 in a 2-column grid).

```java
        if (includeEdge) {
            outRect.left  = spacing - column * spacing / spanCount;
            outRect.right = (column + 1) * spacing / spanCount;

            if (position < spanCount) outRect.top = spacing;
            outRect.bottom = spacing;
        } else { ... }
    }
}
```

The math juggles offsets so that gaps look visually even both **between** cells and **at the edges** of the grid.

Visually (with `includeEdge=true`):

```
┌──────────────────────────────────┐
│  ┌──────────┐    ┌──────────┐    │  ← top edge spacing
│  │  Card 0  │    │  Card 1  │    │
│  │          │    │          │    │
│  └──────────┘    └──────────┘    │
│                                  │  ← gap between rows
│  ┌──────────┐    ┌──────────┐    │
│  │  Card 2  │    │  Card 3  │    │
│  └──────────┘    └──────────┘    │
└──────────────────────────────────┘
   ↑          ↑    ↑          ↑
   │          │    │          │
   left edge  │    │          right edge
              │    │
              between-column gap
```

---

## 15. Tying It All Together — `MainActivity`

Now the orchestrator. Read it slowly:

```java
@AndroidEntryPoint
public class MainActivity extends AppCompatActivity {
```

`@AndroidEntryPoint` — registers this Activity with Hilt so `@Inject` fields get populated. **Without this, `requestManager` would always be null.**

```java
    MovieViewModel mainActivityViewModel;
    ActivityMainBinding binding;
    MoviesAdapter moviesAdapter;
    private final CompositeDisposable disposable = new CompositeDisposable();

    @Inject
    RequestManager requestManager;
```

Fields:
- `binding` — generated from `activity_main.xml`.
- `moviesAdapter` — the paging adapter.
- `disposable` — holds RxJava subscriptions so we can dispose them when the Activity is destroyed (prevents memory leaks).
- `requestManager` — Glide instance, injected by Hilt.

```java
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
```

Inflate the layout via View Binding and set it as the content view.

```java
        if (Utils.API_KEY == null || Utils.API_KEY.isEmpty()) {
            Toast.makeText(this, "Error in API key", Toast.LENGTH_SHORT).show();
        }
```

Quick sanity check on the API key.

```java
        moviesAdapter = new MoviesAdapter(new MovieComparator(), requestManager);
        mainActivityViewModel = new ViewModelProvider(this).get(MovieViewModel.class);
```

Create the adapter, hand it the comparator and Glide. Then ask the framework for our ViewModel — `ViewModelProvider` is what makes the ViewModel survive rotation.

```java
        initRecyclerviewAndAdapter();
```

Set up the grid (more on this method below).

```java
        moviesAdapter.addLoadStateListener(loadStates -> {
            if (loadStates.getRefresh() instanceof LoadState.Error) {
                Throwable error = ((LoadState.Error) loadStates.getRefresh()).getError();
                Log.e("MainActivity", "Paging Refresh Error: ", error);
            }
            if (loadStates.getAppend() instanceof LoadState.Error) {
                Throwable error = ((LoadState.Error) loadStates.getAppend()).getError();
                Log.e("MainActivity", "Paging Append Error: ", error);
            }
            return null;
        });
```

Listen for **two kinds of load state**:
- **Refresh** — the initial load (or after pull-to-refresh).
- **Append** — fetching a *later* page as the user scrolls down.

Both errors are simply logged here.

```java
        disposable.add(mainActivityViewModel.moviePagingDataFlowable
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(moviePagingData -> {
                    moviesAdapter.submitData(getLifecycle(), moviePagingData);
                }));
    }
```

**This is the most important block in the entire app.**

- Subscribe to the ViewModel's `Flowable<PagingData<Movie>>`.
- Observe on the main thread (UI updates must happen on the UI thread).
- For each emitted `PagingData`, hand it to the adapter via `submitData(getLifecycle(), pagingData)`.
- Add the resulting `Disposable` to our `CompositeDisposable`.

`submitData(lifecycle, ...)` ties data collection to the Activity's lifecycle — when the Activity is stopped, collection pauses, and when it resumes, collection resumes.

```java
    @Override
    protected void onDestroy() {
        super.onDestroy();
        disposable.clear();
    }
```

Disposing the subscription prevents the adapter from being held in memory after the activity dies.

```java
    private void initRecyclerviewAndAdapter() {
        GridLayoutManager gridLayoutManager = new GridLayoutManager(this, 2);
        binding.recyclerViewMovies.setLayoutManager(gridLayoutManager);
        binding.recyclerViewMovies.addItemDecoration(new GridSpace(2, 20, true));
```

- `GridLayoutManager(this, 2)` — display items in a 2-column grid.
- Add the `GridSpace` decoration we discussed.

```java
        binding.recyclerViewMovies.setAdapter(
                moviesAdapter.withLoadStateFooter(
                        new MoviesLoadStateAdapter(view -> moviesAdapter.retry())
                )
        );
```

`withLoadStateFooter(...)` — Paging's clever helper that returns a **combined adapter** showing your data on top and a load-state footer at the bottom. The retry lambda calls `moviesAdapter.retry()` which re-attempts the last failed page.

```java
        gridLayoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return (position == moviesAdapter.getItemCount() && moviesAdapter.getItemCount() > 0) ? 2 : 1;
            }
        });
    }
}
```

This is a subtle but important detail. The `LoadStateAdapter` adds one extra item at the bottom — the footer. By default in a grid that footer would occupy only 1 column. We override `getSpanSize` to say:

- For the footer (`position == itemCount`), return `2` (span the full row).
- For every other position, return `1` (normal cell).

Visually:

```
   ┌────────────┐  ┌────────────┐
   │   Movie 0  │  │   Movie 1  │  ← span 1 each
   ├────────────┤  ├────────────┤
   │   Movie 2  │  │   Movie 3  │
   ├────────────┴──┴────────────┤
   │   [   ProgressBar   ]      │  ← span 2 (full width)
   └────────────────────────────┘
```

---

## 16. End-to-End Flow Diagram

Here is the full lifecycle of one scroll → load → render cycle:

```
USER SCROLLS NEAR BOTTOM
            │
            ▼
┌──────────────────────────────────────┐
│ RecyclerView detects approaching end  │
│ (prefetchDistance = 20)              │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ PagingDataAdapter requests next page │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ MoviePagingSource.loadSingle()       │
│   page = 3                           │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ APIClient.getMoviesByPage(3)         │
│  + OkHttp interceptor adds api_key   │
└──────────────┬───────────────────────┘
               │ ───────── network ────▶
               ▼
       ╔═══════════════════════╗
       ║  TMDB Server          ║
       ║  Returns JSON         ║
       ╚═════════┬═════════════╝
                 │
                 ▼
┌──────────────────────────────────────┐
│ Gson parses → MovieResponse          │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ MoviePagingSource wraps in           │
│   LoadResult.Page                    │
│   { data, prevKey=2, nextKey=4 }     │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ Pager emits new PagingData on        │
│ Flowable (cached in ViewModel scope) │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ MainActivity's subscription receives │
│ PagingData on main thread            │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ moviesAdapter.submitData(...)        │
│ DiffUtil computes minimal diff       │
└──────────────┬───────────────────────┘
               │
               ▼
┌──────────────────────────────────────┐
│ onBindViewHolder() runs for new      │
│ visible cells:                       │
│   - Glide loads poster image         │
│   - TextView shows rating            │
└──────────────────────────────────────┘
```

---

## 17. Ideas for New Features

Once you understand the existing code, here are concrete next steps to make this a more useful app — listed roughly in order of difficulty.

### Easy

1. **Secure the API key.** Move `API_KEY` out of `Utils.java` and into `local.properties`, then expose it via `buildConfigField` in `build.gradle.kts`. This prevents the key from ending up on GitHub.
2. **Better placeholder/error UI.** Replace the small centered `ic_image` with a shimmer effect (e.g. Facebook's Shimmer library) while loading.
3. **Show the movie title.** The current cards only display rating. Add `title` to the `Movie` model and a `TextView` to `single_movie_item.xml`.
4. **Pull-to-refresh.** Wrap the `RecyclerView` in a `SwipeRefreshLayout` and call `moviesAdapter.refresh()` on the swipe.
5. **Header load state.** You already have a footer (`withLoadStateFooter`). Use `withLoadStateHeaderAndFooter` to also show the *initial* loading spinner at the top before any data arrives — better than a blank screen.
6. **Empty-state view.** If `LoadState.NotLoading` + `endOfPaginationReached` + `itemCount == 0`, show a "No movies found" message.

### Medium

7. **Movie detail screen.** Tap a card → open a new Activity/Fragment with backdrop, overview, release date, runtime, genres. (TMDB has a `movie/{id}` endpoint.)
8. **Multiple categories.** Add tabs or a bottom nav for Popular / Top Rated / Now Playing / Upcoming. Each tab uses its own `PagingSource` and ViewModel state.
9. **Search.** A search bar that hits TMDB's `search/movie?query=...` endpoint. Use the same Paging machinery but with a different source. Debounce input with RxJava (`.debounce(300, MILLISECONDS)`).
10. **Favourites with Room.** Let the user star movies; store them in a Room database. Then use `RemoteMediator` to combine network + local DB (the classic "offline-first" Paging pattern).
11. **Sort & filter.** By year, by rating, by genre. The TMDB `discover/movie` endpoint supports these as query parameters.
12. **Dark mode polish.** Make sure ratings/backgrounds look good in both themes; use Material color tokens.
13. **Migrate to Kotlin + Compose.** Translate one screen at a time. Paging 3 has first-class Compose support via `collectAsLazyPagingItems()`.

### Advanced

14. **Offline-first caching with `RemoteMediator`.** Cache fetched pages in Room so the app works on the subway. This is the canonical "real production" Paging architecture.
15. **Image transition animations.** When opening the detail screen, use Material Container Transform for a smooth hero animation from the poster card to the detail backdrop.
16. **Personalized recommendations.** If you let users log in to TMDB (OAuth), you can use the `account/{id}/movie/recommendations` endpoint.
17. **Watchlist sync across devices.** Backend via Firebase or your own server.
18. **Accessibility audit.** Add `contentDescription` on `ImageView`s, proper TalkBack labels on rating badges, dynamic font sizing.
19. **Unit tests.** Mock the `APIInterface` and test `MoviePagingSource` returns the right `LoadResult`. Test `MovieComparator` with edge cases.
20. **CI/CD pipeline.** GitHub Actions to run lint + unit tests on every PR, sign the release APK with a CI-stored keystore.

### Stretch / Fun

21. **AR poster viewer.** Long-press a poster → view it in AR using ARCore.
22. **Trailer playback.** TMDB exposes YouTube trailer keys; embed a YouTube player on the detail screen.
23. **Movie night planner.** Pick 2-3 movies → app suggests a runtime-optimised order for the evening.

---

## 📚 Further Reading

- **Paging 3 official guide:** https://developer.android.com/topic/libraries/architecture/paging/v3-overview
- **Retrofit:** https://square.github.io/retrofit/
- **Hilt:** https://developer.android.com/training/dependency-injection/hilt-android
- **RxJava 3:** https://github.com/ReactiveX/RxJava
- **Glide:** https://bumptech.github.io/glide/
- **TMDB API:** https://developer.themoviedb.org/

---

*Happy coding!* 🎬