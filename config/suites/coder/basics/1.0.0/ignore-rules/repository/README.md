# Ignore

`ignored(lines, path)` says whether Git ignores the file `path` when `lines` are the lines of the `.gitignore` file
at the top of the repository. `path` is a file, never a directory, relative to the top and with `/` between its
parts; its parents are directories. There is no other ignore file, and no tracked file.

The rules are those of the documentation of gitignore(5): comments, blank lines, escapes, trailing spaces,
negation, patterns for directories only, anchored patterns, `*`, `?`, ranges and `**`. POSIX character classes such
as `[[:digit:]]` are not needed. Git is not installed for the solution to call.
