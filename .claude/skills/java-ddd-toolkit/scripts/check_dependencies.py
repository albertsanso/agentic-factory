#!/usr/bin/env python3
"""Check that the org.albertsanso libraries are installed and see how a Maven project uses them.

Read-only. Exit status: 0 all artifacts installed, 1 something is missing, 2 bad input.
"""

import argparse
import os
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

GROUP = "org.albertsanso"
ARTIFACTS = [
    "commons-core",
    "commandbus-synchronous-inmemory",
    "querybus-synchronous-inmemory",
    "eventbus-synchronous-inmemory",
]
PARENT = "commons"
DEFAULT_VERSION = "0.0.1-SNAPSHOT"
SOURCE_URL = "https://github.com/albertsanso/commons.git"
SKIP_DIRS = {"target", "node_modules"}


def local_repository(override):
    if override:
        return Path(override).expanduser()
    found = re.search(r"-Dmaven\.repo\.local=(\S+)", os.environ.get("MAVEN_OPTS", ""))
    if found:
        return Path(found.group(1)).expanduser()
    settings = Path.home() / ".m2" / "settings.xml"
    if settings.is_file():
        node = load(settings).find("localRepository")
        if node is not None and node.text:
            return Path(node.text.strip().replace("${user.home}", str(Path.home())))
    return Path.home() / ".m2" / "repository"


def load(path):
    root = ET.parse(path).getroot()
    for element in root.iter():
        element.tag = element.tag.split("}")[-1]  # drop the XML namespace
    return root


def project_poms(root):
    for pom in sorted(root.rglob("pom.xml")):
        parts = pom.relative_to(root).parts
        if not any(p in SKIP_DIRS or p.startswith(".") for p in parts):
            yield pom


def text(node, tag, default=""):
    child = node.find(tag)
    return child.text.strip() if child is not None and child.text else default


def scan_project(root):
    properties, managed, used, spring = {}, {}, {}, []
    poms = []
    for path in project_poms(root):
        try:
            poms.append((path, load(path)))
        except ET.ParseError as error:
            print(f"warning: cannot parse {path}: {error}", file=sys.stderr)
    for _, pom in poms:
        for block in pom.findall("properties"):
            for prop in block:
                properties[prop.tag] = (prop.text or "").strip()

    def resolve(value):
        return re.sub(r"\$\{([^}]+)\}", lambda m: properties.get(m.group(1), m.group(0)), value)

    for path, pom in poms:
        module = str(path.parent.relative_to(root)) or "."
        parent = pom.find("parent")
        if parent is not None and text(parent, "groupId") == "org.springframework.boot":
            spring.append(resolve(text(parent, "version")))
        for dep in pom.findall("dependencyManagement/dependencies/dependency"):
            if text(dep, "groupId") == "org.springframework.boot" and text(dep, "artifactId") == "spring-boot-dependencies":
                spring.append(resolve(text(dep, "version")))
            elif text(dep, "groupId") == GROUP:
                managed[text(dep, "artifactId")] = resolve(text(dep, "version"))
        for dep in pom.findall("dependencies/dependency"):
            if text(dep, "groupId") == GROUP:
                scope = text(dep, "scope")
                label = f"{module} ({scope})" if scope else module
                used.setdefault(text(dep, "artifactId"), []).append((label, resolve(text(dep, "version"))))
    return managed, used, spring


def javax_annotated(root):
    pattern = re.compile(r"^import javax\.(inject|annotation\.(PostConstruct|PreDestroy|Resource))\b", re.M)
    hits = []
    for source in root.rglob("*.java"):
        parts = source.relative_to(root).parts
        if any(p in SKIP_DIRS or p.startswith(".") for p in parts):
            continue
        if pattern.search(source.read_text(encoding="utf-8", errors="replace")):
            hits.append(str(source.relative_to(root)))
    return sorted(hits)


def installed(repo, artifact, version, extension):
    return (repo / GROUP.replace(".", "/") / artifact / version / f"{artifact}-{version}.{extension}").is_file()


def javax_buses(repo, versions):
    """Bus artifacts whose installed jar is still annotated with javax.inject."""
    old = []
    for artifact in ARTIFACTS[1:]:
        for version in sorted(versions):
            jar = repo / GROUP.replace(".", "/") / artifact / version / f"{artifact}-{version}.jar"
            if not jar.is_file():
                continue
            with zipfile.ZipFile(jar) as archive:
                if any(b"javax/inject/" in archive.read(n) for n in archive.namelist() if n.endswith(".class")):
                    old.append(f"{artifact}:{version}")
    return old


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("project", nargs="?", default=".", help="Maven project directory (default: .)")
    parser.add_argument("--repo", help="Maven local repository (default: from MAVEN_OPTS, settings.xml or ~/.m2)")
    args = parser.parse_args()

    root = Path(args.project).resolve()
    if not root.is_dir():
        print(f"error: {root} is not a directory", file=sys.stderr)
        return 2
    repo = local_repository(args.repo)
    has_pom = (root / "pom.xml").is_file()
    managed, used, spring = scan_project(root) if has_pom else ({}, {}, [])

    print(f"Project: {root}" + ("" if has_pom else "  (no pom.xml: checking the local repository only)"))
    print(f"Local repository: {repo}\n")

    missing, seen = [], set()
    for artifact in ARTIFACTS:
        versions = sorted({v for _, v in used.get(artifact, []) if v} | ({managed[artifact]} if artifact in managed else set()))
        for version in versions or [DEFAULT_VERSION]:
            seen.add(version)
            ok = installed(repo, artifact, version, "jar") and installed(repo, artifact, version, "pom")
            if not ok:
                missing.append(f"{artifact}:{version}")
            print(f"{'OK     ' if ok else 'MISSING'} {GROUP}:{artifact}:{version}")
        if has_pom:
            modules = ", ".join(label for label, _ in used.get(artifact, [])) or "no module depends on it"
            print(f"          version managed: {'yes' if artifact in managed else 'no'}; used by: {modules}")

    for version in sorted(seen):
        if installed(repo, "commons-core", version, "jar") and not installed(repo, PARENT, version, "pom"):
            missing.append(f"{PARENT}:{version} (parent POM)")
            print(f"MISSING {GROUP}:{PARENT}:{version} parent POM, so Maven cannot resolve the others")

    majors = {v.split(".")[0] for v in spring if v[:1].isdigit()}
    if majors:
        print(f"\nSpring Boot: {', '.join(sorted(set(spring)))}")
        if any(int(m) >= 4 for m in majors):
            print("  Spring Framework 7 ignores javax.inject annotations.")
            old = javax_buses(repo, seen)
            if old:
                print(f"  These installed libraries still use them: {', '.join(old)}")
                print("  Rebuild from a jakarta.inject checkout, or declare the buses as @Bean methods (references/wiring.md).")
            hits = javax_annotated(root)
            if hits:
                print(f"  {len(hits)} project file(s) import javax annotations that Spring will ignore:")
                for hit in hits[:10]:
                    print(f"    {hit}")
                if len(hits) > 10:
                    print(f"    ... and {len(hits) - 10} more")

    if missing:
        print(f"\nResult: MISSING {', '.join(missing)}")
        print("Build and install them from a checkout of the libraries:")
        print(f"  git clone {SOURCE_URL}   # only if there is no checkout yet")
        print("  mvn -f <checkout>/pom.xml install   # or a project's ./mvnw with the same arguments")
        return 1
    print("\nResult: all artifacts are installed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
