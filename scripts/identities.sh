#!/bin/sh
# Creates the keys of the processes and the tokens of API users, in .asf of the current directory.
# Needs only a shell and OpenSSL.
set -eu

usage() {
    echo "Usage: $0 init | add-user <name> <requester|operator|auditor> [<approver role>...] [--github <login>]" >&2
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
        auditor) [ -z "$approves" ] || fail "An auditor reads and decides nothing, so it cannot approve as $approves" ;;
        *) fail "The role is requester, operator or auditor, not '$role'" ;;
    esac
    [ -f "$users" ] || fail "$users is missing. Run '$0 init' first."
    grep -q '^users:' "$users" || fail "$users has no line 'users:'"
    if sed -n 's/^[ -]*name:[ ]*//p' "$users" | tr -d "\"'\r" | sed 's/[ ]*$//' | grep -qxF -- "$name"; then
        fail "There is already a user '$name'"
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
    mv "$new" "$users"
    echo "Added $name as $role${approves:+, who approves as $approves}${github:+, with the GitHub login $github}. The token is shown only now:" >&2
    echo "$token"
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
    *) usage ;;
esac
