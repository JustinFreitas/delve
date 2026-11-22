const fs = require("fs");
const path = require("path");

// Load delve's own secrets from a gitignored delve.env (KEY=VALUE per line) and hand them to the JVM
// as environment variables. Keeping them here (not in this committed file, and not a shared global
// env var) lets delve's DISCORD_TOKEN stay separate from ukulele's. delve.properties resolves these
// via ${DISCORD_TOKEN}, ${WEB_ENABLED}, etc.
function loadEnv() {
  const env = {};
  const file = path.join(__dirname, "delve.env");
  if (fs.existsSync(file)) {
    for (const line of fs.readFileSync(file, "utf8").split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith("#")) continue;
      const i = line.indexOf("=");
      if (i > 0) env[line.slice(0, i).trim()] = line.slice(i + 1).trim();
    }
  }
  // Web mode is opt-in. Bot-only stays fully headless (web-application-type=none). Only when web is
  // enabled do we start the servlet stack, and only when a real OAuth client id is present do we
  // register the Discord provider — Boot rejects an empty OAuth client id at startup otherwise.
  if (String(env.WEB_ENABLED || "").toLowerCase() === "true") {
    env.WEB_APP_TYPE = "servlet";
    if (env.DISCORD_OAUTH_CLIENT_ID) {
      const r = "SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_DISCORD_";
      env[r + "CLIENT_ID"] = env.DISCORD_OAUTH_CLIENT_ID;
      env[r + "CLIENT_SECRET"] = env.DISCORD_OAUTH_CLIENT_SECRET || "";
      env[r + "CLIENT_NAME"] = "Discord";
      env[r + "SCOPE"] = "identify";
      env[r + "AUTHORIZATION_GRANT_TYPE"] = "authorization_code";
      env[r + "REDIRECT_URI"] = "{baseUrl}/login/oauth2/code/discord";
    }
  }
  return env;
}

module.exports = {
  apps: [{
    name: "delve",
    // The jar is the "script"; PM2 spawns the JVM directly (no shell/.bat), matching ukulele.
    script: "build/libs/delve.jar",
    // Absolute path, not bare "java": PM2's own PATH resolves that to an installed JDK 17 ahead of
    // this one, but the jar is built against build.gradle's Java 25 toolchain -- a version mismatch
    // that only surfaces as an UnsupportedClassVersionError crash loop at PM2 spawn time, not a build
    // failure, since gradle itself always uses the toolchain JDK regardless of what's first on PATH.
    interpreter: fs.existsSync("C:/Program Files/Zulu/zulu-25/bin/java.exe")
      ? "C:/Program Files/Zulu/zulu-25/bin/java.exe"
      : path.join(process.env.USERPROFILE || 'C:\\Users\\justi', '.jdks', 'azul-25.0.2', 'bin', 'java.exe').replace(/\\/g, '/'),
    // --enable-native-access=ALL-UNNAMED silences the Java 25 restricted-method warning (matches bootRun).
    // -XX:+UseCompactObjectHeaders (JEP 519, JDK 25) halves object header size (128 -> 64 bits) to trim
    // heap overhead inside the tight 192 MB SerialGC budget.
    interpreter_args: "--enable-native-access=ALL-UNNAMED -XX:+UseCompactObjectHeaders -XX:+UseSerialGC -Xms32m -Xmx192m -XX:MaxMetaspaceSize=128m -jar",
    cwd: __dirname,            // H2 ./database + delve.env resolve relative to the repo root
    autorestart: true,        // PM2 owns the JVM PID, so crash-restart works
    watch: false,
    env: loadEnv()
  }]
};
