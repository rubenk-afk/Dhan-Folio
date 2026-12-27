#!/bin/zsh
set -eu
cd "${0:A:h}"
export PATH=/opt/homebrew/bin:/usr/local/bin:$PATH
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
exec python3 lesson.py --persistent
