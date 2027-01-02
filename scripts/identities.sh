#!/bin/sh
# Creates the keys of the processes, the tokens of API users and their passwords for the portal, in .asf of the current directory.
# Needs only a shell and OpenSSL.
set -eu

usage() {
    echo "Usage: $0 init | add-user <name> <requester|operator|auditor|monitor> [<approver role>...] [--github <login>] [--slack <member ID>] | set-password <name>" >&2
    exit 2
}

fail() {
    echo "$0: $1" >&2
    exit 1
}

# Everything that is created here is readable only by its owner.
umask 077

dir=.asf
users=$dir/users.yaml

init() {
    mkdir -p "$dir/keys" "$dir/public-keys"
    for service in control-plane llm-gateway tool-gateway agent-worker; do
        key=$dir/keys/$service.key
        public=$dir/public-keys/$service.pub
        if [ ! -e "$key" ]; then
            # A public key without its private key belongs to a process that runs elsewhere.
            if [ -e "$public" ]; then
                continue
            fi
            openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$key"
            echo "Created $key" >&2
        fi
        if [ ! -e "$public" ]; then
            openssl pkey -in "$key" -pubout -out "$public"
            echo "Created $public" >&2
        fi
    done
    if [ ! -e "$users" ]; then
        echo 'users: []' > "$users"
        echo "Created $users" >&2
    fi
}

add_user() {
    name=$1
    role=$2
    shift 2
    approves=
    github=
    slack=
    while [ $# -gt 0 ]; do
        approver=$1
        shift
        if [ "$approver" = --github ]; then
            [ $# -gt 0 ] || fail "--github needs a login on GitHub"
            github=$1
            shift
            # Up to 39 letters, digits and single hyphens, which neither start nor end it.
            case $github in
                '' | -* | *- | *--* | *[!A-Za-z0-9-]*) fail "A GitHub login is letters, digits and single hyphens, not '$github'" ;;
            esac
            [ ${#github} -le 39 ] || fail "A GitHub login has at most 39 characters"
            continue
        fi
        if [ "$approver" = --slack ]; then
            [ $# -gt 0 ] || fail "--slack needs a member ID of Slack"
            slack=$1
            shift
            # U or W, then 2 to 31 capital letters and digits.
            case $slack in
                [UW]??*) ;;
                *) fail "A member ID of Slack looks like U012AB3CD, not '$slack'" ;;
            esac
            case $slack in
                *[!A-Z0-9]*) fail "A member ID of Slack looks like U012AB3CD, not '$slack'" ;;
            esac
            [ ${#slack} -le 32 ] || fail "A member ID of Slack has at most 32 characters"
            continue
        fi
        case $approver in
            requester) fail "The approver role 'requester' is reserved: it stands for the person who submitted an intent" ;;
            '' | [!a-z]* | *[!a-z0-9-]* | *- | *--*) fail "An approver role is lower-case words with hyphens, not '$approver'" ;;
        esac
        approves=${approves:+$approves, }$approver
    done
    case $name in
        '' | *[!A-Za-z0-9._@-]*) fail "A name may hold letters, digits and . _ @ - only" ;;
    esac
    case $role in
        requester | operator) ;;
        auditor)
            [ -z "$approves" ] || fail "An auditor reads and decides nothing, so it cannot approve as $approves"
            [ -z "$slack" ] || fail "An auditor reads and decides nothing, so it cannot have a Slack account"
            ;;
        monitor)
            [ -z "$approves$github$slack" ] || fail "A monitor only reports alerts: it takes no approver role, --github or --slack"
            ;;
        *) fail "The role is requester, operator, auditor or monitor, not '$role'" ;;
    esac
    [ -f "$users" ] || fail "$users is missing. Run '$0 init' first."
    grep -q '^users:' "$users" || fail "$users has no line 'users:'"
    if sed -n 's/^[ -]*name:[ ]*//p' "$users" | tr -d "\"'\r" | sed 's/[ ]*$//' | grep -qxF -- "$name"; then
        fail "There is already a user '$name'"
    fi
    if [ -n "$slack" ] && sed -n 's/^[ -]*slack:[ ]*//p' "$users" | tr -d "\"'\r" | sed 's/[ ]*$//' | grep -qxF -- "$slack"; then
        fail "Another user has the Slack account $slack"
    fi
    token=asf_$(openssl rand -hex 32)
    hash=$(printf %s "$token" | openssl dgst -sha256 -r | cut -d ' ' -f 1)
    # As the entries that are there are indented.
    indent=$(sed -n 's/^\( *\)- .*/\1/p' "$users" | head -n 1)
    [ -n "$indent" ] || grep -q '^- ' "$users" || indent='  '
    new=$users.new
    sed 's/^users:[ ]*\[[ ]*\][ ]*$/users:/' "$users" > "$new"
    [ -z "$(tail -c 1 "$new")" ] || echo >> "$new"
    printf '%s- name: "%s"\n%s  role: %s\n%s  token-sha256: %s\n' \
        "$indent" "$name" "$indent" "$role" "$indent" "$hash" >> "$new"
    [ -z "$approves" ] || printf '%s  approves: [%s]\n' "$indent" "$approves" >> "$new"
    [ -z "$github" ] || printf '%s  github: %s\n' "$indent" "$github" >> "$new"
    [ -z "$slack" ] || printf '%s  slack: %s\n' "$indent" "$slack" >> "$new"
    mv "$new" "$users"
    echo "Added $name as $role${approves:+, who approves as $approves}${github:+, with the GitHub login $github}${slack:+, with the Slack account $slack}. The token is shown only now:" >&2
    echo "$token"
}

# The password is read from the terminal without showing it, or from the first line of the input: never from an argument,
# which every user of the machine can see.
read_password() {
    if [ -t 0 ]; then
        trap 'stty echo; echo >&2; exit 130' INT TERM
        stty -echo
        printf 'Password: ' >&2
        IFS= read -r password || true
        printf '\nThe same again: ' >&2
        IFS= read -r repeated || true
        stty echo
        trap - INT TERM
        echo >&2
        [ "$password" = "$repeated" ] || fail "The two differ. Nothing was changed."
    else
        IFS= read -r password || true
    fi
    [ -n "$password" ] || fail "The password is empty. Nothing was changed."
    [ ${#password} -le 200 ] || fail "A password has at most 200 characters"
}

set_password() {
    name=$1
    [ -f "$users" ] || fail "$users is missing. Run '$0 init' first."
    sed -n 's/^[ -]*name:[ ]*//p' "$users" | tr -d "\"'\r" | sed 's/[ ]*$//' | grep -qxF -- "$name" \
        || fail "There is no user '$name'. Add one with '$0 add-user'."
    # A monitor with a password would keep the control plane from starting.
    WANTED=$name awk '
        function check() { if (mine && monitor) found = 1; mine = 0; monitor = 0 }
        /^ *- / { check() }
        /^[ -]*name:/ { value = $0; sub(/^[ -]*name:[ ]*/, "", value); gsub(/["\047\r]/, "", value); sub(/[ ]*$/, "", value)
            if (value == ENVIRON["WANTED"]) mine = 1 }
        /^[ -]*role:[ ]*["\047]?monitor/ { monitor = 1 }
        END { check(); exit found }' "$users" || fail "'$name' is a monitor, which has no password"
    read_password
    iterations=600000
    salt=$(openssl rand -hex 8)
    # The first 32 bytes of what OpenSSL derives as a key are PBKDF2 with HMAC-SHA-256. It encrypts nothing here.
    hash=$(printf '%s\n' "$password" | openssl enc -aes-256-cbc -pbkdf2 -iter "$iterations" -md sha256 -S "$salt" -P -pass stdin \
        | sed -n 's/^key *= *//p' | tr 'A-F' 'a-f')
    [ ${#hash} -eq 64 ] || fail "OpenSSL could not derive a hash. Nothing was changed."
    new=$users.new
    # An entry starts with a hyphen and lasts until the next one. An earlier password in it is replaced.
    WANTED=$name STORED="pbkdf2-sha256:$iterations:$salt:$hash" awk '
        function flush(  i, last) {
            last = 0
            for (i = 1; i <= count; i++) if (lines[i] !~ /^[ \t\r]*(#.*)?$/) last = i
            for (i = 1; i <= count; i++) {
                if (!(mine && lines[i] ~ /^ *password:/)) print lines[i]
                if (mine && i == last) printf "%s  password: \"%s\"\n", indent, ENVIRON["STORED"]
            }
            count = 0
            mine = 0
        }
        /^ *- / { flush(); indent = $0; sub(/-.*/, "", indent) }
        {
            lines[++count] = $0
            if ($0 ~ /^[ -]*name:/) {
                value = $0
                sub(/^[ -]*name:[ ]*/, "", value)
                gsub(/["\047\r]/, "", value)
                sub(/[ ]*$/, "", value)
                if (value == ENVIRON["WANTED"]) mine = 1
            }
        }
        END { flush() }' "$users" > "$new"
    mv "$new" "$users"
    [ ${#password} -ge 12 ] || echo "Warning: this password has fewer than 12 characters, so it is easy to guess." >&2
    echo "Set the password of $name. Restart the control plane, which reads the users when it starts." >&2
}

case ${1-} in
    init)
        [ $# -eq 1 ] || usage
        init
        ;;
    add-user)
        [ $# -ge 3 ] || usage
        shift
        add_user "$@"
        ;;
    set-password)
        [ $# -eq 2 ] || usage
        set_password "$2"
        ;;
    *) usage ;;
esac
