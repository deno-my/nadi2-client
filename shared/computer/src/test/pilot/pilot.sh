#!/bin/sh
# Runs the computer-use pilot from the folder installPilot made. See PilotMain.kt.
cd "$(dirname "$0")" || exit 1
exec java -cp 'classes:lib/*' com.nadi2.client.computer.pilot.PilotMainKt "$@"
