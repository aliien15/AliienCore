# 🪐 AliienCore

**AliienCore** is a lightweight, highly optimized utility library designed for Bukkit/Paper Minecraft plugins (Java 21). It eliminates boilerplate code by providing robust, chainable builders and utilities for modern, Folia-compatible plugin development.

## 📚 Documentation
For complete documentation of all my plugins (that use this library), visit the [Aliien Docs](https://aliien.gitbook.io/aliien-docs/).

---

## 🚀 Getting Started

To use AliienCore in your premium plugins, you need to compile it locally and shade it into your project.

### 1. Installation
Clone the repository and install it to your local Maven repository:
```bash
git clone https://github.com/aliien15/AliienCore
cd AliienCore # (or whatever directory you want to have it in)
mvn clean install
```

Then, add it as a dependency in your plugin's `pom.xml` and shade it:
```xml
<dependency>
    <groupId>com.aliiensmp</groupId>
    <artifactId>AliienCore</artifactId>
    <version>1.0.0</version>
</dependency>
```

All four JDBC drivers (MySQL, MariaDB, SQLite, and H2) are marked `provided`
and excluded from the AliienCore JAR to keep it small. Caffeine, HikariCP, and BoostedYAML
are bundled and relocated. Database helpers still support all four backends,
but your plugin must make its chosen driver available at runtime, for example
through its runtime library configuration or by explicitly shading that driver.
AliienCore's provided drivers are not transitive runtime dependencies.

| Backend | Driver dependency | Driver class |
| --- | --- | --- |
| MySQL | `com.mysql:mysql-connector-j:26.10.0` | `com.mysql.cj.jdbc.Driver` |
| MariaDB | `org.mariadb.jdbc:mariadb-java-client:4.0.0` | `org.mariadb.jdbc.Driver` |
| SQLite | `org.xerial:sqlite-jdbc:3.55.0.0` | `org.sqlite.JDBC` |
| H2 | `com.h2database:h2:2.2.224` | `org.h2.Driver` |

Supply only the drivers you use; do not assume a server exposes a compatible
copy to your plugin. If shading a driver, merge JDBC service registrations with
Maven Shade's `ServicesResourceTransformer`. Preserve SQLite's native resources
and original package layout, and keep `org.h2.Driver` available for the H2 helper.

### 2. Initialization
All plugins utilizing this library **must** initialize the core in their `onEnable()` method before using any features. You can initialize everything by default, or selectively toggle features to avoid registering unnecessary events:

```java
@Override
public void onEnable() {
    // Option A: Initialize all core features (Menus, Database, Chat Prompts)
    AliienCore.init(this);

    // Option B: Selectively initialize (enableMenus, enableDatabase, enableChatPrompts)
    AliienCore.init(this, true, false, true);
}
```

---

## ✨ Features & Modules

* **Strict Async & Folia Compatibility:** Built with absolute Folia compatibility in mind. Global and entity tasks are handled natively via schedulers without `BukkitRunnable`, and all File I/O and database operations are strictly non-blocking. Use the global `AliienCore.IS_FOLIA` constant for universal platform checks.
* **Initialization:** Overloaded initialization allows selective enabling of features (menus, databases, chat prompts) to optimize event registry per-plugin.
* **Chat Prompts:** A 100% Folia-safe system to capture asynchronous player text input. Automatically manages timeout `ScheduledTask`s, cancels previous prompts to prevent memory leaks, and handles chat, command, and quit events cleanly without manual listeners.
* **GUIs (Menu System):** Create robust menus using `AliienGUI`. Features an internal, raw-slot-based master lock that handles all click-routing, shift-click blocking, dupe-protection, and zero need for manual `InventoryClickEvent` listeners.
* **ItemBuilder:** A chainable builder for creating standard and custom items, featuring native support for PersistentDataContainers (PDC), custom model data, and glowing effects. Seamlessly integrates with GUIs via `.buildClickable()`.
* **Database Manager:** Centralized database handling using HikariCP for connection pooling. Supports SQLite (with forced safe file-locking), MySQL, MariaDB, and H2 (in-memory or file-based). All reads/writes are completely asynchronous and protected with `PreparedStatement` placeholders.
* **Duration & Time Utilities:** Parse strings like `1d2h30m` cleanly into Java `Duration` objects via regex. Format durations back into highly customizable formats (`SHORT`, `LONG`, `CLOCK`), and safely convert durations or strings directly into server ticks for Folia schedulers.
* **ColorUtils:** A bulletproof text formatter that flawlessly bridges modern Adventure `MiniMessage` tags (`<red>`) with legacy ampersand codes (`&c`) and hex codes (`&#ffffff`). It applies `<!italic>` by default. Caffeine caches up to 4,096 formatted messages of 256 characters or fewer. Entries expire after 10 minutes without access.
* **MessageUtils:** Cleanly send messages with native support for vararg placeholder replacements and MiniMessage parsing.
* **SoundUtils:** Parse config strings (e.g., `SOUND_KEY:VOLUME:PITCH`) into `CustomSound` records. Natively supports both Bukkit Vanilla Enums and Custom Resource Pack strings, handling all null-safety and playback routing.
* **Configs:** Generate and manage advanced configuration files easily with native `BoostedYAML` integration. Bind static variables directly to config paths using the `@Key` annotation to instantly map raw values.
* **UpdateChecker:** An asynchronous, generic GitHub Gist update checker to easily notify admins of new plugin releases.
* **Player Utilities:** Safe inventory management (drop-on-full).
* **Debug Utilities:** Use our DebugUtils class to automatically manage a debug mode in your plugin, but setting up console messages with different logging levels and only sending them if intended.

---

## 💻 Code Examples

### Chat Prompts (Async Text Input)
Capture player input safely without writing manual chat listeners. Fully Folia-safe and automatically handles timeouts, cancellations, and overlapping prompts.

```java
import com.aliiensmp.core.input.chat.ChatPrompt;

public void promptPlayer(Player player) {
    MessageUtils.send(player, Settings.PREFIX, "Type your reason in chat, or type 'cancel' to abort.");

    // Starts a prompt with a 1200 tick (60 second) timeout
    ChatPrompt.startPrompt(player, 1200L,
        input -> {
            // Success callback (Executes off the main thread from AsyncChatEvent)
            MessageUtils.send(player, Settings.PREFIX, "You typed: " + input);
        },
        () -> {
            // Cancel/Timeout callback
            MessageUtils.send(player, Settings.PREFIX, "<red>Action cancelled or timed out.");
        }
    );
}
```

### Configuration Binding
Easily map config values directly to public static variables to avoid passing instances around.

```java
import com.aliiensmp.core.config.ConfigManager;
import dev.dejvokep.boostedyaml.YamlDocument;

public class Settings {

    @Key("messages.prefix")
    public static String PREFIX;

    @Key("settings.default-sound")
    public static String DEFAULT_SOUND;

    // I recommend putting this in the main class and make it not receive any args, but anywhere works
    public static void load(Plugin plugin) {
        YamlDocument config = ConfigManager.loadConfig(plugin, "config.yml");
        ConfigManager.bindConfig(config, new Settings());
    }
}
```

### Database Operations (Async)
Never write raw JDBC connection logic. Use the centralized manager for completely asynchronous, non-blocking queries.

```java
// Initialization (e.g., in onEnable)
AliienCore.getDatabase().connectH2(this, "database.db"); // Or connectSQLite, connectMySQL

// Asynchronous Write (INSERT/UPDATE/DELETE)
String insertQuery = "INSERT INTO players (uuid, coins) VALUES (?, ?)";
AliienCore.getDatabase().executeAsync(insertQuery, player.getUniqueId().toString(), 100);

// Asynchronous Read (SELECT)
String selectQuery = "SELECT coins FROM players WHERE uuid = ?";
AliienCore.getDatabase().queryAsync(selectQuery, rs -> {
    if (rs.next()) {
        return rs.getInt("coins");
    }
    return 0; // Default if not found
}, player.getUniqueId().toString()).thenAccept(coins -> {
    MessageUtils.send(player, null, "You have " + coins + " coins!");
});
```

### Duration & Time Utilities
Parse complex string formats down to Java `Duration` objects, format remaining times cleanly, or calculate exact server ticks for Folia schedulers.

```java
import com.aliiensmp.core.utils.DurationUtils;
import java.time.Duration;

// Parse input strings directly into standard Java Durations
Duration tempMuteTime = DurationUtils.parse("2d12h30m");

// Format durations into customizable human-readable text layouts
String shortFormat = DurationUtils.format(tempMuteTime, DurationUtils.Style.SHORT); // Output: "2d 12h 30m"
String longFormat  = DurationUtils.format(tempMuteTime, DurationUtils.Style.LONG);  // Output: "2 Days 12 Hours 30 Minutes"

// Format for actionbars, bossbars, or scoreboards
Duration timer = Duration.ofMinutes(4).plusSeconds(12);
String clockFormat = DurationUtils.format(timer, DurationUtils.Style.CLOCK);        // Output: "04:12"

// Safely convert durations or parse strings straight to server ticks (20 ticks = 1 second)
long entityDelayTicks = DurationUtils.toTicks(Duration.ofMinutes(5));
long schedulerTicks   = DurationUtils.toTicks("1h30m");
```

### Creating Interactive GUIs
Zero Bukkit boilerplate. No manual listeners needed.

```java
public void openMenu(Player player) {
    AliienGUI menu = new AliienGUI("My Custom Menu", 3); // Title and rows

    ItemBuilder sword = new ItemBuilder(Material.DIAMOND_SWORD)
            .setName("<red>Epic Sword")
            .setLore("&7Click to receive this sword!")
            .addFlags(ItemFlag.HIDE_ATTRIBUTES);

    // Build as a ClickableItem to automatically handle InventoryClickEvents
    menu.setItem(13, sword.buildClickable(event -> {
        player.getInventory().addItem(new ItemStack(Material.DIAMOND_SWORD));
        player.closeInventory();

        // Using SoundUtils and MessageUtils
        CustomSound sound = SoundUtils.parse("ENTITY_EXPERIENCE_ORB_PICKUP:1.0:1.0");
        sound.play(player);

        MessageUtils.send(player, Settings.PREFIX, "<green>You claimed your sword!");
    }));

    menu.open(player);
}
```

---

## Building and testing

Use Java 21 and `./mvnw clean verify` to run the unit, property, MockBukkit,
and packaging tests with Maven. See [the testing guide](docs/testing.md)
for dependency-upgrade comparisons, database integration tests, and coverage reports.

## 🤝 Contributing
Pull requests are welcome! If you have a highly reusable utility class that you think belongs in the core library, feel free to open a PR. Ensure that any contributions adhere to the core philosophy: strict async compliance, Folia compatibility, and zero Bukkit boilerplate.
