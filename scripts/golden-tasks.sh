#!/usr/bin/env bash
# Builds the repository "golden-tasks" that the shipped suites of agent evaluations start from: one branch without a
# parent for each task, from the files under its repository/ folder. The author, date and object format are fixed, and
# no Git setting of this machine counts, so the commit IDs are always those that the task.yaml files name.
#
#   scripts/golden-tasks.sh <directory>     # the directory must be empty or missing
#
# Then add the directory to config/repositories.yaml under the name golden-tasks. See README.md ("Evaluate agents").
set -euo pipefail

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
suites=${ASF_SUITES_DIR:-$root/config/suites}
if [ $# -ne 1 ]; then
    echo "usage: $0 <directory>" >&2
    exit 2
fi
target=$1
if [ -e "$target" ] && [ -n "$(ls -A "$target")" ]; then
    echo "$target is not empty" >&2
    exit 1
fi

export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null GIT_CONFIG_NOSYSTEM=1
export GIT_AUTHOR_NAME=golden-tasks GIT_AUTHOR_EMAIL=golden-tasks@localhost GIT_AUTHOR_DATE='2000-01-01T00:00:00Z'
export GIT_COMMITTER_NAME=golden-tasks GIT_COMMITTER_EMAIL=golden-tasks@localhost
export GIT_COMMITTER_DATE=$GIT_AUTHOR_DATE
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_TEMPLATE_DIR

git init --quiet --bare --object-format=sha1 --template= "$target"
target=$(cd "$target" && pwd)
# The same bytes and modes everywhere: nothing of the file system or of the user's settings decides.
settings=(-c core.autocrlf=false -c core.eol=lf -c core.filemode=false -c core.excludesFile=/dev/null
    -c core.attributesFile=/dev/null -c core.symlinks=true -c core.precomposeunicode=false)

first=
shopt -s nullglob
for task in "$suites"/*/*/*/*/repository; do
    relative=${task#"$suites"/}
    branch=${relative%/repository}
    index=$(mktemp -u)
    GIT_INDEX_FILE=$index git "${settings[@]}" --git-dir="$target" --work-tree="$task" add --all --force .
    tree=$(GIT_INDEX_FILE=$index git --git-dir="$target" write-tree)
    rm -f "$index"
    # The message names the task and nothing else, so that a task that a new suite version keeps has the same commit.
    commit=$(git --git-dir="$target" commit-tree "$tree" -m "${branch##*/}")
    git --git-dir="$target" update-ref "refs/heads/$branch" "$commit"
    first=${first:-$branch}
    echo "$branch $commit"
done
if [ -z "$first" ]; then
    echo "there is no task with a repository folder in $suites" >&2
    exit 1
fi
git --git-dir="$target" symbolic-ref HEAD "refs/heads/$first"
