# Releases & Prism Launcher Auto-Updating

Pre-alpha and release builds are built automatically by GitHub Actions (`.github/workflows/release.yml`), published to **GitHub Releases**, and exposed as a **Packwiz 1.1.0** manifest on **GitHub Pages** so Prism Launcher instances can auto-update on launch with zero external services.

---

## One-Time GitHub Repository Setup

Before publishing your first release, enable GitHub Pages via Actions and allow release tags to deploy:

1. Open **Repository Settings → Pages**.
2. Under **Build and deployment → Source**, choose **GitHub Actions**.
3. Open **Repository Settings → Environments → `github-pages` → Deployment branches and tags**.
4. Click **Add deployment branch or tag rule** → choose **Tag** → enter `v*` → **Add rule** (by default GitHub only allows `main`, which blocks tag-triggered releases).

Once enabled, every release workflow publishes the auto-updater manifest to:
`https://conasg.github.io/minecraft-military/pack.toml`

---

## Publishing a Pre-Alpha Release

### Option A: Push a SemVer Git Tag (recommended)
```bash
git tag -s v0.1.0-alpha.1 -m "Pre-alpha 1"
git push origin v0.1.0-alpha.1
```
- Any tag containing a hyphen (e.g. `v0.1.0-alpha.1`, `v0.1.0-beta.2`, `v0.1.0-rc.1`) is automatically marked as a **GitHub Pre-release**.
- A clean tag like `v0.1.0` is published as a standard release.

### Option B: Run Manually from the GitHub Actions Tab
1. Open **Actions → Release & Prism Auto-Updater → Run workflow**.
2. Enter the version without the leading `v` (e.g. `0.1.0-alpha.1`).
3. Keep **Mark GitHub Release as a pre-release** and **Update the Prism Launcher Packwiz auto-updater** checked (or uncheck Pages if you want a private test release that does not roll out to friends' Prism instances yet).

### What the Release Workflow Does
1. Runs all four pure-Java `:core:test` suites.
2. Compiles all four `:fabric` mods with `-Pmod_version=<version>` and runs headless Fabric GameTests.
3. Stages the 4 playable JARs (excluding `-sources.jar`) plus `SHA256SUMS.txt` and publishes the GitHub Release with auto-generated notes.
4. Reads the exact asset download URLs from the published release, runs `scripts/generate_packwiz.py`, and deploys `pack.toml`, `index.toml`, `mods/*.pw.toml`, and `index.html` to GitHub Pages.

---

## Setting Up Auto-Updates in Prism Launcher (Client)

Only our 4 mods (`acoustics`, `overpressure`, `modern_engineering`, `modern_warfare`) are managed by Packwiz. Any other mods you or your friends add in Prism (Fabric API, Sodium, Iris, Sound Physics Remastered, shaders, etc.) are left completely untouched.

### Manual One-Time Setup
1. In Prism Launcher, click **Add Instance** → Minecraft **`26.3`** with **Fabric Loader `0.20.1+`** (ensure the instance uses **Java 25**).
2. Install **Fabric API** (`0.166.2+26.3+`) via Prism's **Mods → Download mods** button (plus optional mods like Sound Physics Remastered, Sodium, and Iris).
3. Download the latest [`packwiz-installer-bootstrap.jar`](https://github.com/packwiz/packwiz-installer-bootstrap/releases/latest) and drop it directly into the instance's `.minecraft` folder (**Edit Instance → Folder → Open .minecraft**).
4. In **Edit Instance → Settings → Custom commands**, check **Custom commands** and paste into **Pre-launch command**:
   ```bash
   "$INST_JAVA" -jar packwiz-installer-bootstrap.jar https://conasg.github.io/minecraft-military/pack.toml
   ```
5. Click **Launch**. On every launch, `packwiz-installer` checks `pack.toml`, replaces outdated JARs with the latest release, verifies SHA-256 checksums, and boots Minecraft.

### Sharing a Ready-to-Go Instance with Friends
To save your friends from doing steps 1–4:
1. Configure a clean instance on your machine (do not include your personal saves/servers/options if you don't want to share them).
2. Right-click the instance → **Export → Prism Launcher (`.zip`)**, keeping `packwiz-installer-bootstrap.jar` and the instance settings checked.
3. Send the `.zip` to your friends — they just click **Add Instance → Import** in Prism Launcher and click **Launch**.

---

## Auto-Updating a Dedicated Server (Optional)

The exact same GitHub Pages manifest works for headless Fabric servers. In your server directory (with `packwiz-installer-bootstrap.jar` alongside your server launcher):

```bash
java -jar packwiz-installer-bootstrap.jar -g -s server https://conasg.github.io/minecraft-military/pack.toml
```

Run that before starting the Fabric server JAR to keep server and clients on the exact same pre-alpha build.
