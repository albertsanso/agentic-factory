# Ranges

`matches(version, range)` says whether a version of Semantic Versioning 2.0.0 lies in a range, following the rules
of npm.

- A version is `MAJOR.MINOR.PATCH`, optionally with `-prerelease` and `+build`, as semver.org defines them,
  including precedence. Build metadata never matters.
- A range is one or more comparator sets separated by `||`; a version lies in the range if it lies in one set.
- A set is one or more comparators separated by spaces, and all must hold. A comparator is `<`, `<=`, `>`, `>=` or
  `=` (or nothing, which means `=`) directly followed by a version; or `^version` or `~version`; or
  `version - version` as a whole set, which includes both ends.
- In a comparator, the version may be partial (`1` or `1.2`) or have `x`, `X` or `*` as a part, and everything after
  such a part is ignored. `*`, `x` or an empty set means any version. A partial or x-version stands for all versions
  that fill it in: `1.2` or `1.2.x` is `>=1.2.0 <1.3.0`, `>1.2` is `>=1.3.0`, `<=1.2` is `<1.3.0`, `<1.2` is
  `<1.2.0`, and in `1.2 - 2.3` the upper end is `<2.4.0`.
- `~1.2.3` is `>=1.2.3 <1.3.0` and `~1` is `>=1.0.0 <2.0.0`.
- `^` allows changes that keep the first part that is not zero: `^1.2.3` is `<2.0.0`, `^0.2.3` is `<0.3.0`,
  `^0.0.3` is `<0.0.4`. With partial versions, `^0.0` is `<0.1.0` and `^0` is `<1.0.0`.
- A version with a prerelease lies in a set only if it satisfies every comparator and one comparator of that set
  names a version with a prerelease and the same `MAJOR.MINOR.PATCH`. So `1.2.4-beta` is not in `^1.2.3`, and
  `1.2.3-rc.2` is in `^1.2.3-rc.1`. Any version also excludes prereleases.
- A version or range that is not of this form throws `IllegalArgumentException`.
