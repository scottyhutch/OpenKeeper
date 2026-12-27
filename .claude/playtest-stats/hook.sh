#!/bin/sh
# Records playtest results (stats.py), as the hook of .claude/settings.json. Without a working Python 3.8 it does
# nothing, so that it disturbs nobody. Other arguments than none go to stats.py, e.g. "sh hook.sh show".
dir=${0%/*}
[ $# -gt 0 ] || set -- hook
for python in python3 python py; do
    # run it: on Windows "python3" can be the stub of the Microsoft Store, which is found but does not work
    if "$python" -c 'import sys; sys.exit(sys.version_info < (3, 8))' </dev/null >/dev/null 2>&1; then
        "$python" -I "$dir/stats.py" "$@"
        exit 0
    fi
done
exit 0
