#!/usr/bin/env bash
# Starts the server with every recommended switch on (deployment/recommended-flags.txt)
# plus the tuned values that were used with that set on a world of about 100 bots.
#
# Run it from the server folder (the one with server.jar and the compiled overlay/ folder):
#   bash /path/to/repo/deployment/start-server.sh
# Options:
#   --plain       start with no switches (the older, simpler bots)
#   --no-tuned    recommended switches only, without the tuned number values
# Extra JVM options can go in JAVA_OPTS (default -Xmx2g), for example JAVA_OPTS="-Xmx3g".
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
flags_file="$here/recommended-flags.txt"
plain=0; tuned=1
for a in "$@"; do
  case "$a" in
    --plain) plain=1 ;;
    --no-tuned) tuned=0 ;;
    *) echo "unknown option: $a (use --plain or --no-tuned)" >&2; exit 2 ;;
  esac
done

[ -f server.jar ] || { echo "server.jar not found: run this from the server folder" >&2; exit 1; }
[ -d overlay ] || { echo "overlay/ not found: compile the add-ons first (INSTALL.md step 2)" >&2; exit 1; }

sep=":"
case "$(uname -s 2>/dev/null)" in MINGW*|MSYS*|CYGWIN*) sep=";" ;; esac

args=(); n=0
if [ "$plain" = 0 ]; then
  while IFS= read -r line; do
    line="${line%$'\r'}"
    [[ "$line" =~ ^[a-z][A-Za-z0-9.]*$ ]] && { args+=("-D$line=true"); n=$((n+1)); }
  done < "$flags_file"
  if [ "$tuned" = 1 ]; then
    args+=(-Dbots.magic.superheat.ceilX=1.6 -Dclerk.bandDayRounds=24 -Dclerk.bandDiv=1
           -Dclerk.roundCap=60000 -Dcoinwatch.ref=250000 -Dquest.p92Fix.cap=2)
  fi
  echo "Starting with $n recommended switches on$([ "$tuned" = 1 ] && echo ' plus the tuned values') (--plain to start without them)."
else
  echo "Starting with no switches (older, simpler bots)."
fi

# shellcheck disable=SC2086
exec java ${JAVA_OPTS:--Xmx2g} ${args[@]+"${args[@]}"} -cp "overlay${sep}server.jar" core.Server
