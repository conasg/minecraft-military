#!/usr/bin/env python3
"""Generate a Packwiz 1.1.0 manifest + GitHub Pages status page for a release.

Consumes the four staged release JARs (acoustics, overpressure, modern_engineering,
modern_warfare) and emits:
  - mods/<mod_id>.pw.toml
  - mods/<slug>.pw.toml for other people's mods that players may tick (OPTIONAL_MODS)
  - index.toml
  - pack.toml
  - .nojekyll
  - index.html

Download URLs are taken directly from GitHub's `gh release view --json assets`
output when `--assets-json` is provided (guaranteeing exact URL matches), or
constructed from `--base-url` for local dry-runs.
"""

from __future__ import annotations

import argparse
import hashlib
import html
import json
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import quote

MODS: list[tuple[str, str]] = [
    ("acoustics", "Acoustics"),
    ("overpressure", "Overpressure"),
    ("modern_engineering", "Modern Engineering"),
    ("modern_warfare", "Modern Warfare"),
]


@dataclass(frozen=True)
class OptionalMod:
    """Somebody else's mod. The pack only holds its address, so each player gets it from its author's page on Modrinth."""

    slug: str
    name: str
    filename: str
    url: str
    sha512: str
    ticked: bool
    description: str
    side: str = "client"


@dataclass(frozen=True)
class SupportedMod:
    """Somebody else's mod that we have tried together with OPTIONAL_MODS and ours. Players install it themselves."""

    slug: str
    name: str
    version: str
    place: str
    description: str


# Sodium, Iris and Voxy only work with each other at these versions: Voxy 0.2.20 refuses Iris 1.12 and newer, Sodium 0.9.3 and newer refuses the
# Iris before that. Change them together, and see docs/DISTANT_VIEW.md first. GLA is left out on purpose: with it this Voxy
# starts on a Mac, and then crashes, as it comes without its libraries for the Mac.
OPTIONAL_MODS_MINECRAFT = "26.3"
OPTIONAL_MODS: list[OptionalMod] = [
    OptionalMod(
        slug="sound-physics-remastered",
        name="Sound Physics Remastered",
        filename="sound-physics-remastered-fabric-1.5.5+26.3.jar",
        url="https://cdn.modrinth.com/data/qyVF9oeo/versions/JETFdFk8/sound-physics-remastered-fabric-1.5.5%2B26.3.jar",
        sha512="fc3ef434e742216b8f7bd6ba69de83d982e3d7a7494176f2dd96e67eaf705c1bb839f1d775d5e420d39e081e0a5c4d5d4887bbced2966b1e1f4c8a396490861e",
        ticked=True,
        description="Echoes in rooms, caves and streets, and sounds muffled by walls.",
    ),
    OptionalMod(
        slug="simple-voice-chat",
        name="Simple Voice Chat",
        filename="voicechat-fabric-2.6.28+26.3.jar",
        url="https://cdn.modrinth.com/data/9eGKb6K1/versions/6mgv79ZZ/voicechat-fabric-2.6.28%2B26.3.jar",
        sha512="51393686a3bb7a7f8c1aaec6d6a43add22e46e7c5ebe660e35b2e91bf4fc2c861f60106a9e64791aeacf54cf724cc9727e4b86b9e9f40568bfa5465ab0e72770",
        ticked=True,
        description="Talk to players nearby, and over the Tactical Radio. The server needs it too.",
        side="both",
    ),
    OptionalMod(
        slug="sodium",
        name="Sodium",
        filename="sodium-fabric-0.9.2+mc26.3.jar",
        url="https://cdn.modrinth.com/data/AANobbMI/versions/bAZQdGpg/sodium-fabric-0.9.2%2Bmc26.3.jar",
        sha512="f3f260f204b8ce5e8777c2c73f537956755ec61f3817b0b78b5e5568e8aa40f14891f146475075109747665c7c88a45ca0ca9a8df3c68d79c58ecdaa8d8c4b93",
        ticked=True,
        description="Higher frame rate. Required by Iris and Voxy.",
    ),
    OptionalMod(
        slug="iris",
        name="Iris Shaders",
        filename="iris-fabric-1.11.7+mc26.3.jar",
        url="https://cdn.modrinth.com/data/YL57xq9U/versions/vTN4NRGW/iris-fabric-1.11.7%2Bmc26.3.jar",
        sha512="d8d3312f77fc52a48e4a6cd836fda33669bdebcb4de0b8c0d30adc808b287330a533e0baef355cc1ce6336a26851d9775369a802a4666b7b7a6266af20088f42",
        ticked=True,
        description="Shader packs, which you add yourself. Requires Sodium from this list.",
    ),
    OptionalMod(
        slug="voxy",
        name="Voxy",
        filename="voxy-0.2.20-beta.jar",
        url="https://cdn.modrinth.com/data/fxxUqruK/versions/iIrM8ZKQ/voxy-0.2.20-beta.jar",
        sha512="ab502017b3241e1307717ca426ba564f1450ddb7d9d37e95759e57ee5edc7cb014aa48628f51f6010ffd2a410dadf1f4eea7ba86c0da6233059c0a6120157a01",
        ticked=True,
        description="Land, craters and explosions thousands of blocks away. Windows and Linux only. Requires Sodium from this list. "
        "If you use Iris, tick Iris here too.",
    ),
]


# Tried in one game with everything in OPTIONAL_MODS. README.md has the same list: change both together.
SUPPORTED_MODS: list[SupportedMod] = [
    SupportedMod("lithium", "Lithium", "0.26.6", "Client and server", "Faster game logic."),
    SupportedMod("c2me-fabric", "C2ME", "0.4.2-alpha.0.134", "Client and server", "Makes new land faster."),
    SupportedMod("scalablelux", "ScalableLux", "0.3.0-alpha.0.7", "Client and server", "Faster light updates."),
    SupportedMod("ferrite-core", "FerriteCore", "9.0.0", "Client and server", "Uses less memory."),
    SupportedMod("immediatelyfast", "ImmediatelyFast", "1.17.2", "Client", "Faster drawing."),
    SupportedMod("badoptimizations", "BadOptimizations", "3.0.3", "Client", "Many small savings."),
    SupportedMod("entityculling", "Entity Culling", "1.12.3", "Client", "Skips what is hidden behind walls."),
    SupportedMod("sodium-extra", "Sodium Extra", "0.9.5", "Client", "More video settings. Newer versions do not accept this Sodium."),
]


def optional_metafile(mod: OptionalMod) -> str:
    return (
        f"name = {toml_str(mod.name)}\n"
        f"filename = {toml_str(mod.filename)}\n"
        f"side = {toml_str(mod.side)}\n"
        f"\n"
        f"[download]\n"
        f"url = {toml_str(mod.url)}\n"
        f'hash-format = "sha512"\n'
        f"hash = {toml_str(mod.sha512)}\n"
        f"\n"
        f"[option]\n"
        f"optional = true\n"
        f"default = {str(mod.ticked).lower()}\n"
        f"description = {toml_str(mod.description)}\n"
    )


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def toml_str(value: str) -> str:
    escaped = value.replace("\\", "\\\\").replace('"', '\\"')
    return f'"{escaped}"'


def find_mod_jar(jars_dir: Path, mod_id: str) -> Path:
    candidates = sorted(
        p
        for p in jars_dir.glob(f"{mod_id}-*.jar")
        if not p.name.endswith("-sources.jar")
    )
    if len(candidates) != 1:
        found = [p.name for p in candidates]
        raise SystemExit(
            f"Expected exactly 1 JAR for '{mod_id}' in {jars_dir}, found {len(candidates)}: {found}"
        )
    return candidates[0]


def load_asset_urls(assets_json: Path) -> dict[str, str]:
    payload = json.loads(assets_json.read_text(encoding="utf-8"))
    assets = payload["assets"] if isinstance(payload, dict) else payload
    urls: dict[str, str] = {}
    for asset in assets:
        name = asset.get("name")
        url = asset.get("url") or asset.get("browser_download_url")
        if name and url:
            urls[name] = url
    return urls


def write_utf8_lf(path: Path, text: str) -> bytes:
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = text.replace("\r\n", "\n").encode("utf-8")
    path.write_bytes(raw)
    return raw


def render_index_html(
    *,
    pack_name: str,
    version: str,
    tag: str,
    minecraft_version: str,
    fabric_loader: str,
    fabric_api: str,
    repo: str,
    pages_url: str,
    mod_entries: list[dict[str, str]],
) -> str:
    pack_toml_url = f"{pages_url.rstrip('/')}/pack.toml"
    release_url = f"https://github.com/{repo}/releases/tag/{quote(tag)}"
    prelaunch_cmd = f'"$INST_JAVA" -jar packwiz-installer-bootstrap.jar {pack_toml_url}'

    rows = "\n".join(
        f"""        <tr>
          <td><strong>{html.escape(m['name'])}</strong></td>
          <td><a href="{html.escape(m['url'])}"><code>{html.escape(m['filename'])}</code></a></td>
          <td><code class="hash">{html.escape(m['sha256'][:16])}…</code></td>
        </tr>"""
        for m in mod_entries
    )
    optional_rows = "\n".join(
        f"""        <tr>
          <td><a href="https://modrinth.com/mod/{html.escape(m.slug)}"><strong>{html.escape(m.name)}</strong></a></td>
          <td><code>{html.escape(m.filename)}</code></td>
          <td>{html.escape(m.description)}</td>
        </tr>"""
        for m in OPTIONAL_MODS
    )

    supported_rows = "\n".join(
        f"""        <tr>
          <td><a href="https://modrinth.com/mod/{html.escape(m.slug)}"><strong>{html.escape(m.name)}</strong></a></td>
          <td><code>{html.escape(m.version)}</code></td>
          <td>{html.escape(m.place)}</td>
          <td>{html.escape(m.description)}</td>
        </tr>"""
        for m in SUPPORTED_MODS
    )

    return f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>{html.escape(pack_name)} — Prism Auto-Updater</title>
  <style>
    :root {{ color-scheme: dark light; }}
    body {{
      font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
      max-width: 820px;
      margin: 2.5rem auto;
      padding: 0 1.25rem;
      line-height: 1.55;
    }}
    h1 {{ margin-bottom: 0.25rem; }}
    .meta {{ opacity: 0.78; margin-top: 0; }}
    pre {{
      padding: 0.9rem 1rem;
      border-radius: 8px;
      overflow-x: auto;
      background: rgba(127, 127, 127, 0.14);
      border: 1px solid rgba(127, 127, 127, 0.28);
    }}
    table {{ width: 100%; border-collapse: collapse; margin-top: 0.75rem; }}
    th, td {{
      text-align: left;
      padding: 0.5rem 0.6rem;
      border-bottom: 1px solid rgba(127, 127, 127, 0.25);
    }}
    .hash {{ font-size: 0.85em; opacity: 0.8; }}
    button {{
      margin-top: 0.4rem;
      padding: 0.4rem 0.8rem;
      border-radius: 6px;
      border: 1px solid rgba(127, 127, 127, 0.4);
      background: transparent;
      cursor: pointer;
      font: inherit;
    }}
  </style>
</head>
<body>
  <h1>{html.escape(pack_name)}</h1>
  <p class="meta">
    Latest published build: <strong>{html.escape(version)}</strong>
    (<a href="{html.escape(release_url)}">Release {html.escape(tag)}</a>)
    &middot; Minecraft <code>{html.escape(minecraft_version)}</code>
    &middot; Fabric Loader <code>{html.escape(fabric_loader)}+</code>
    &middot; Fabric API <code>{html.escape(fabric_api)}+</code>
  </p>

  <h2>Prism Launcher Auto-Update Setup (One-Time)</h2>
  <ol>
    <li>Create a Minecraft <strong>{html.escape(minecraft_version)}</strong> + <strong>Fabric {html.escape(fabric_loader)}+</strong> instance in Prism Launcher and install <strong>Fabric API</strong>.</li>
    <li>Download <a href="https://github.com/packwiz/packwiz-installer-bootstrap/releases/latest"><code>packwiz-installer-bootstrap.jar</code></a> and place it in your instance's <code>.minecraft</code> folder.</li>
    <li>Open <strong>Edit Instance &rarr; Settings &rarr; Custom commands</strong>, check <strong>Custom commands</strong>, and set <strong>Pre-launch command</strong> to:</li>
  </ol>
  <pre><code id="cmd">{html.escape(prelaunch_cmd)}</code></pre>
  <button type="button" onclick="navigator.clipboard.writeText(document.getElementById('cmd').textContent)">Copy pre-launch command</button>

  <h2>Included Mods (Auto-Synced)</h2>
  <table>
    <thead>
      <tr><th>Mod</th><th>File</th><th>SHA-256</th></tr>
    </thead>
    <tbody>
{rows}
    </tbody>
  </table>

  <h2>Optional Mods (Installed by the Updater)</h2>
  <p>All are ticked at first; untick any you do not want. They are downloaded from their authors' pages on Modrinth, and kept at versions that work together. Do not update them yourself: newer versions of Sodium and Iris do not work with Voxy.</p>
  <table>
    <thead>
      <tr><th>Mod</th><th>File</th><th>What it does</th></tr>
    </thead>
    <tbody>
{optional_rows}
    </tbody>
  </table>

  <h2>Also Recommended</h2>
  <p>Install these yourself. We have tried these versions together with everything above, on Fabric API <code>{html.escape(fabric_api)}</code>.</p>
  <table>
    <thead>
      <tr><th>Mod</th><th>Version</th><th>Where</th><th>What it does</th></tr>
    </thead>
    <tbody>
{supported_rows}
    </tbody>
  </table>
  <p>There are also recipes for Create, should you use it.</p>

  <p class="meta" style="margin-top: 2rem;">
    Packwiz manifest: <a href="pack.toml"><code>pack.toml</code></a> &middot;
    <a href="index.toml"><code>index.toml</code></a> &middot;
    <a href="https://github.com/{html.escape(repo)}">GitHub Repository</a>
  </p>
</body>
</html>
"""


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate Packwiz 1.1.0 manifest for GitHub Pages.")
    parser.add_argument("--jars-dir", type=Path, required=True, help="Directory containing the 4 release JARs.")
    parser.add_argument("--out-dir", type=Path, required=True, help="Output directory for the Pages site.")
    parser.add_argument("--version", required=True, help="Release version string (e.g. 0.1.0-alpha.1).")
    parser.add_argument("--tag", required=True, help="Git release tag (e.g. v0.1.0-alpha.1).")
    parser.add_argument("--minecraft-version", required=True, help="Minecraft version (e.g. 26.3).")
    parser.add_argument("--fabric-loader", required=True, help="Fabric Loader version (e.g. 0.20.1).")
    parser.add_argument("--fabric-api", required=True, help="Fabric API version (e.g. 0.166.2+26.3).")
    parser.add_argument("--repo", required=True, help="GitHub owner/repo (e.g. conasg/minecraft-military).")
    parser.add_argument("--pages-url", required=True, help="Public GitHub Pages base URL.")
    parser.add_argument("--pack-name", default="Minecraft Military Ecosystem")
    parser.add_argument("--author", default="Conasg")
    url_group = parser.add_mutually_exclusive_group(required=True)
    url_group.add_argument("--assets-json", type=Path, help="JSON output from `gh release view --json assets`.")
    url_group.add_argument("--base-url", help="Fallback download base URL (for local dry-runs).")
    args = parser.parse_args()

    if args.minecraft_version != OPTIONAL_MODS_MINECRAFT:
        raise SystemExit(
            f"OPTIONAL_MODS are for Minecraft {OPTIONAL_MODS_MINECRAFT}, not {args.minecraft_version}: choose new versions of them first."
        )

    asset_urls = load_asset_urls(args.assets_json) if args.assets_json else {}

    out_dir: Path = args.out_dir
    out_dir.mkdir(parents=True, exist_ok=True)

    index_entries: list[tuple[str, str]] = []
    mod_entries: list[dict[str, str]] = []

    for mod_id, display_name in MODS:
        jar_path = find_mod_jar(args.jars_dir, mod_id)
        jar_sha256 = sha256_file(jar_path)

        if args.assets_json:
            if jar_path.name not in asset_urls:
                raise SystemExit(
                    f"Asset '{jar_path.name}' not found in {args.assets_json}; "
                    f"available: {sorted(asset_urls)}"
                )
            download_url = asset_urls[jar_path.name]
        else:
            download_url = f"{args.base_url.rstrip('/')}/{quote(jar_path.name)}"

        pw_rel = f"mods/{mod_id}.pw.toml"
        pw_content = (
            f"name = {toml_str(display_name)}\n"
            f"filename = {toml_str(jar_path.name)}\n"
            f'side = "both"\n'
            f"\n"
            f"[download]\n"
            f"url = {toml_str(download_url)}\n"
            f'hash-format = "sha256"\n'
            f"hash = {toml_str(jar_sha256)}\n"
        )
        pw_bytes = write_utf8_lf(out_dir / pw_rel, pw_content)
        index_entries.append((pw_rel, sha256_bytes(pw_bytes)))
        mod_entries.append(
            {
                "id": mod_id,
                "name": display_name,
                "filename": jar_path.name,
                "url": download_url,
                "sha256": jar_sha256,
            }
        )

    for mod in OPTIONAL_MODS:
        pw_rel = f"mods/{mod.slug}.pw.toml"
        pw_bytes = write_utf8_lf(out_dir / pw_rel, optional_metafile(mod))
        index_entries.append((pw_rel, sha256_bytes(pw_bytes)))

    index_lines = ['hash-format = "sha256"', ""]
    for rel_path, file_hash in index_entries:
        index_lines.extend(
            [
                "[[files]]",
                f"file = {toml_str(rel_path)}",
                f"hash = {toml_str(file_hash)}",
                "metafile = true",
                "",
            ]
        )
    index_bytes = write_utf8_lf(out_dir / "index.toml", "\n".join(index_lines))
    index_sha256 = sha256_bytes(index_bytes)

    pack_content = (
        f"name = {toml_str(args.pack_name)}\n"
        f"author = {toml_str(args.author)}\n"
        f"version = {toml_str(args.version)}\n"
        f'pack-format = "packwiz:1.1.0"\n'
        f"\n"
        f"[index]\n"
        f'file = "index.toml"\n'
        f'hash-format = "sha256"\n'
        f"hash = {toml_str(index_sha256)}\n"
        f"\n"
        f"[versions]\n"
        f"minecraft = {toml_str(args.minecraft_version)}\n"
        f"fabric = {toml_str(args.fabric_loader)}\n"
    )
    write_utf8_lf(out_dir / "pack.toml", pack_content)
    write_utf8_lf(out_dir / ".nojekyll", "")
    write_utf8_lf(
        out_dir / "index.html",
        render_index_html(
            pack_name=args.pack_name,
            version=args.version,
            tag=args.tag,
            minecraft_version=args.minecraft_version,
            fabric_loader=args.fabric_loader,
            fabric_api=args.fabric_api,
            repo=args.repo,
            pages_url=args.pages_url,
            mod_entries=mod_entries,
        ),
    )

    print(f"Generated Packwiz 1.1.0 manifest for {args.version} in {out_dir}")
    for m in mod_entries:
        print(f"  - {m['filename']} ({m['sha256'][:12]}...) -> {m['url']}")
    for mod in OPTIONAL_MODS:
        print(f"  - optional: {mod.filename} -> {mod.url}")


if __name__ == "__main__":
    main()
