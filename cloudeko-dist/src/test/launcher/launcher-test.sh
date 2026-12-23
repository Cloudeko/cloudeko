#!/bin/sh
# Tests the launcher of an assembled distribution folder against its real binaries, with copies of the weather
# example as projects:
#
#   cloudeko-dist/src/test/launcher/launcher-test.sh cloudeko-dist/target/cloudeko-linux-x64
set -u

distribution="$(cd "${1:?the distribution folder}" && pwd -P)"
example="$(cd "$(dirname "$0")/../../../../examples/weather" && pwd -P)"
scratch="$(mktemp -d)"
failures=0
XDG_RUNTIME_DIR="$scratch/xdg"
export XDG_RUNTIME_DIR

copy_example() {
  mkdir -p "$1"
  for file in cloudeko.yaml dev.vars.yaml staging.vars.yaml production.vars.yaml; do
    cp "$example/$file" "$1/"
  done
}

check() {
  if [ "$2" = true ]; then
    echo "PASS $1"
  else
    echo "FAIL $1"
    failures=$((failures + 1))
  fi
}

contains() {
  case "$1" in *"$2"*) echo true ;; *) echo false ;; esac
}

runtime_id() {
  printf '%s' "$1" | sha256sum | cut -c 1-8
}

workload_pid() {
  tr -d ' \n' < "$1/.cloudeko/environments/dev/state.json" | grep -o '"pid":[0-9]*' | head -n 1 | cut -d: -f2
}

is_alive() {
  ps -p "$1" -o args= 2>/dev/null | grep -q cloudeko-supervisor && echo true || echo false
}

cleanup() {
  for launcher in "$distribution/cloudeko --project $scratch/project" "$scratch/broken/cloudeko --project $scratch/project" \
    "$scratch/bundle/cloudeko" "$distribution/cloudeko --project $scratch/live" "$scratch/staged/cloudeko" \
    "$distribution/cloudeko --project $scratch/plain" "$distribution/cloudeko --project $long"; do
    $launcher shutdown > /dev/null 2>&1
  done
  rm -rf "$scratch" "/tmp/cloudeko-$(id -u)/$(runtime_id "$scratch/plain/.cloudeko")"
  rmdir "/tmp/cloudeko-$(id -u)" 2>/dev/null
}
trap cleanup EXIT

project="$scratch/project"
copy_example "$project"
data="$project/.cloudeko"
runtime="$XDG_RUNTIME_DIR/cloudeko/$(runtime_id "$data")"
long="$scratch/$(printf '%080d' 0)"

output="$("$distribution/cloudeko" --project "$project" secret list --env dev 2>&1)"
check "starts the supervisor when none runs" "$([ $? -eq 0 ] && [ -f "$data/supervisor.pid" ] && echo true || echo false)"
first="$(cat "$data/supervisor.pid")"
check "runs the command once the three sockets open" "$(contains "$output" "SECRET")"
check "says that it starts the services and when they are ready" "$(echo "$output" | head -n 1 | grep -Eq "^Starting the services of $data\.\.\. ready in [0-9]+\.[0-9]s$" && echo true || echo false)"
check "keeps the supervisor running after the command" "$(is_alive "$first")"
check "has the supervisor start kms and artifacts" "$([ -S "$runtime/kms.sock" ] && [ -S "$runtime/artifacts.sock" ] && echo true || echo false)"
check "opens the sockets in \$XDG_RUNTIME_DIR/cloudeko/<ID>" "$([ -S "$runtime/supervisor.sock" ] && [ "$(ls "$XDG_RUNTIME_DIR/cloudeko")" = "$(runtime_id "$data")" ] && echo true || echo false)"
check "names the runtime folder by 8 hex digits of the data folder's path" "$(echo "$(runtime_id "$data")" | grep -Eq '^[0-9a-f]{8}$' && echo true || echo false)"
check "keeps no socket in the data folder" "$([ -z "$(find "$data" -type s)" ] && echo true || echo false)"

output="$("$distribution/cloudeko" --project "$project" secret list --env dev 2>&1)"
check "reuses the running supervisor" "$([ "$(cat "$data/supervisor.pid")" = "$first" ] && echo true || echo false)"
check "says nothing about the services it did not start" "$([ "$(contains "$output" "Starting the services")" = false ] && echo true || echo false)"

output="$(cd "$project" && "$distribution/cloudeko" secret list --env dev 2>&1)"
check "takes the current folder as the project" "$([ "$(cat "$data/supervisor.pid")" = "$first" ] && echo "$(contains "$output" "SECRET")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" stop --env dev 2>&1)"
check "passes stop with an environment to bin/cloudeko and keeps the supervisor" "$([ $? -eq 0 ] && [ "$(is_alive "$first")" = true ] && echo "$(contains "$output" "Stopped every workload of dev.")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" stop 2>&1)"
check "passes a bare stop to bin/cloudeko, which asks for the environment" "$([ $? -eq 2 ] && [ "$(is_alive "$first")" = true ] && echo "$(contains "$output" "--env")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" plan --env 2>&1)"
check "reports a missing value of --env as missing" "$([ $? -eq 2 ] && [ "$(contains "$output" "Unknown argument")" = false ] && echo "$(contains "$output" "Option --env was specified, but no value was given.")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" validate --runtime "$scratch/elsewhere" 2>&1)"
check "refuses a runtime folder of its own" "$([ $? -eq 1 ] && echo "$(contains "$output" "The launcher sets --runtime.")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" shutdown 2>&1)"
check "stops the supervisor" "$([ "$(is_alive "$first")" = false ] && [ ! -f "$data/supervisor.pid" ] && echo "$(contains "$output" "Stopped the supervisor of $data.")" || echo false)"
check "stops kms and artifacts with it" "$(pgrep -f "$data/services.yaml" > /dev/null && echo false || echo true)"

output="$("$distribution/cloudeko" --project "$project" shutdown 2>&1)"
check "says so and succeeds when no supervisor runs" "$([ $? -eq 0 ] && echo "$(contains "$output" "No supervisor runs for $data.")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" validate --data "$scratch/elsewhere" 2>&1)"
check "refuses a data folder of its own" "$([ $? -eq 1 ] && echo "$(contains "$output" "The launcher sets --data.")" || echo false)"

mkdir -p "$scratch/empty"
output="$("$distribution/cloudeko" --project "$scratch/empty" validate 2>&1)"
check "refuses a project without cloudeko.yaml" "$([ $? -eq 1 ] && echo "$(contains "$output" "$scratch/empty has no cloudeko.yaml.")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" validate 2>&1)"
check "validates without starting the services" "$([ $? -eq 0 ] && [ ! -f "$data/supervisor.pid" ] && [ ! -e "$runtime/supervisor.sock" ] && [ "$(contains "$output" "Starting the services")" = false ] && echo "$(contains "$output" "cloudeko.yaml is valid")" || echo false)"

output="$("$distribution/cloudeko" --project "$project" update list --env dev 2>&1)"
check "lists the updates without starting the services" "$([ ! -f "$data/supervisor.pid" ] && [ ! -e "$runtime/supervisor.sock" ] && [ "$(contains "$output" "Starting the services")" = false ] && echo "$(contains "$output" "The project has no updates.")" || echo false)"

output="$("$distribution/cloudeko" 2>&1)"
check "prints the usage without starting anything" "$([ $? -eq 2 ] && [ ! -f "$data/supervisor.pid" ] && echo "$(contains "$output" "Usage: cloudeko")" || echo false)"

copy_example "$long"
output="$("$distribution/cloudeko" --project "$long" secret list --env dev 2>&1)"
check "runs a project whose data folder path is too long for a socket" "$([ $? -eq 0 ] && [ -S "$XDG_RUNTIME_DIR/cloudeko/$(runtime_id "$long/.cloudeko")/supervisor.sock" ] && echo "$(contains "$output" "SECRET")" || echo false)"
"$distribution/cloudeko" --project "$long" shutdown > /dev/null 2>&1

output="$("$distribution/cloudeko" --project "$project" secret list --env dev 2>&1)"
check "gives the same data folder the same runtime folder each time it starts" "$([ $? -eq 0 ] && [ -S "$runtime/supervisor.sock" ] && echo true || echo false)"
check "gives each data folder its own runtime folder" "$([ "$(runtime_id "$long/.cloudeko")" != "$(runtime_id "$data")" ] && [ -d "$XDG_RUNTIME_DIR/cloudeko/$(runtime_id "$long/.cloudeko")" ] && [ -d "$runtime" ] && echo true || echo false)"
"$distribution/cloudeko" --project "$project" shutdown > /dev/null 2>&1

plain="$scratch/plain"
copy_example "$plain"
plain_runtime="/tmp/cloudeko-$(id -u)/$(runtime_id "$plain/.cloudeko")"
output="$(env -u XDG_RUNTIME_DIR "$distribution/cloudeko" --project "$plain" secret list --env dev 2>&1)"
check "opens the sockets in /tmp/cloudeko-<UID>/<ID> without \$XDG_RUNTIME_DIR" "$([ $? -eq 0 ] && [ -S "$plain_runtime/supervisor.sock" ] && [ -S "$plain_runtime/kms.sock" ] && echo true || echo false)"
"$distribution/cloudeko" --project "$plain" shutdown > /dev/null 2>&1

deep="$scratch/$(printf '%090d' 0)"
deep_socket="$deep/cloudeko/$(runtime_id "$data")/supervisor.sock"
output="$(XDG_RUNTIME_DIR="$deep" "$distribution/cloudeko" --project "$project" secret list --env dev 2>&1)"
check "refuses a runtime folder whose socket path is too long" "$([ $? -eq 1 ] && [ ! -f "$data/supervisor.pid" ] && echo "$(contains "$output" "The socket path $deep_socket is $(printf '%s' "$deep_socket" | wc -c | tr -d ' ') bytes long, and a Unix domain socket path can be at most 106 bytes.")" || echo false)"

cp -R "$distribution" "$scratch/bundle"
cp -R "$distribution/bin" "$scratch/bundle/bin.next"
echo staged > "$scratch/bundle/bin.next/staged.txt"
copy_example "$scratch/bundle"
output="$("$scratch/bundle/cloudeko" secret list --env dev 2>&1)"
check "runs a bundle from its own data folder" "$([ $? -eq 0 ] && [ -f "$scratch/bundle/data/supervisor.pid" ] && echo true || echo false)"
check "moves the staged binaries to bin before it starts the supervisor" "$([ -f "$scratch/bundle/bin/staged.txt" ] && [ ! -e "$scratch/bundle/bin.next" ] && [ ! -e "$scratch/bundle/bin.old" ] && echo true || echo false)"
output="$("$scratch/bundle/cloudeko" --project "$project" validate 2>&1)"
check "refuses --project in a bundle" "$([ $? -eq 1 ] && echo "$(contains "$output" "is a bundle")" || echo false)"
"$scratch/bundle/cloudeko" shutdown > /dev/null 2>&1

cp -R "$distribution" "$scratch/broken"
printf '#!/bin/sh\nexec sleep 300\n' > "$scratch/broken/bin/cloudeko-kms"
output="$("$scratch/broken/cloudeko" --project "$project" secret list --env dev 2>&1)"
check "names the socket that never opens" "$([ $? -eq 1 ] && echo "$(contains "$output" "$runtime/kms.sock did not open within 30 s.")" || echo false)"
check "puts the failure on a line of its own" "$(echo "$output" | grep -q "^$runtime/kms.sock did not open" && echo true || echo false)"
"$scratch/broken/cloudeko" --project "$project" shutdown > /dev/null 2>&1
check "stops a supervisor whose service never opened its socket" "$([ ! -f "$data/supervisor.pid" ] && echo true || echo false)"

live="$scratch/live"
mkdir -p "$live"
cat > "$live/cloudeko.yaml" <<YAML
name: live
version: 1.0.0
labels:
  os: [linux]
  arch: [x64]
targets:
  - {os: linux, arch: x64}
environments:
  dev: {mode: live, values: dev.vars.yaml}
workloads:
  keys:
    run: always
    command: ["$distribution/bin/cloudeko-kms", "\${self.data}/keys", "\${self.runtime}/keys.sock"]
    ready: {socket: "\${self.runtime}/keys.sock"}
YAML
echo "{}" > "$live/dev.vars.yaml"
output="$("$distribution/cloudeko" --project "$live" dev < /dev/null 2>&1)"
check "stops every workload and the supervisor when dev ends" "$([ $? -eq 0 ] && [ ! -f "$live/.cloudeko/supervisor.pid" ] && ! pgrep -f "$live/.cloudeko" > /dev/null && echo "$(contains "$output" "Stopped every workload and the supervisor of $live/.cloudeko.")" || echo false)"
check "keeps the state when dev ends" "$([ -f "$live/.cloudeko/environments/dev/state.json" ] && echo true || echo false)"
live_runtime="$XDG_RUNTIME_DIR/cloudeko/$(runtime_id "$live/.cloudeko")"
check "gives a workload its own folder in the runtime folder" "$(tr -d ' \n' < "$live/.cloudeko/environments/dev/state.json" | grep -q "\"runtime\":\"$live_runtime/dev/keys\"" && echo true || echo false)"
check "removes the runtime folder of every workload when dev ends" "$([ -d "$live_runtime" ] && [ ! -e "$live_runtime/dev" ] && echo true || echo false)"
first_pid="$(workload_pid "$live")"
output="$("$distribution/cloudeko" --project "$live" dev < /dev/null 2>&1)"
status=$?
second_pid="$(workload_pid "$live")"
check "starts every workload again when dev runs again" "$([ "$status" -eq 0 ] && [ -n "$first_pid" ] && [ -n "$second_pid" ] && [ "$first_pid" != "$second_pid" ] && [ "$(contains "$output" "No changes.")" = false ] && echo "$(contains "$output" "  + workloads.keys")" || echo false)"
check "stops every workload again when the second dev ends" "$([ ! -f "$live/.cloudeko/supervisor.pid" ] && ! pgrep -f "$live/.cloudeko" > /dev/null && echo true || echo false)"

[ "$failures" -eq 0 ] && echo "All checks passed." || echo "$failures checks failed."
[ "$failures" -eq 0 ]
