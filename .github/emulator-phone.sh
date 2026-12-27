#!/bin/sh
# What only shows on a whole phone: updates, backup, killed app, restart
set -eu
.github/test-goals-survive.sh
.github/test-recording.sh
.github/test-reminder.sh
