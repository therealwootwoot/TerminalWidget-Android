#!/usr/bin/env bash
set -euo pipefail

# Pin the same instrumented Android runtimes used by the RC22 Robolectric suites.
root=org/robolectric/android-all-instrumented
mkdir -p "$HOME/.m2/repository/$root"
cd "$HOME/.m2/repository/$root"
while read -r digest version; do
  jar="$version/android-all-instrumented-$version.jar"
  mkdir -p "$version"
  verify() { echo "$digest  $1" | sha256sum --check --status; }
  if [[ -f "$jar" ]] && verify "$jar"; then continue; fi
  for repo in https://repo.maven.apache.org/maven2 https://maven-central.storage-download.googleapis.com/maven2; do
    if curl --fail --location --retry 2 --retry-max-time 90 --max-time 120 \
        "$repo/$root/$jar" -o "$jar.part"; then break; fi
  done
  verify "$jar.part"
  mv "$jar.part" "$jar"
done <<'RUNTIMES'
712196356bf61fbcb186f41135c33e6d3416be31543d7be120a33bc898cc1208 8.0.0_r4-robolectric-r1-i7
3fdac2d463f431c6b8d83b9d0ca739e795de75fffedee648c6761bd4bd864701 14-robolectric-10818077-i7
33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f 15-robolectric-12650502-i7
RUNTIMES
