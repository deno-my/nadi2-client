#!/bin/zsh
# check-watch.sh <built iPhone app>: whether the Watch app is inside it, with the names an update needs.
APP=$1 WATCH=$1/Watch/Nadi2Watch.app
FACE=$WATCH/PlugIns/Nadi2WatchComplications.appex
bad=0
value() { /usr/libexec/PlistBuddy -c "Print :$2" "$1/Info.plist" 2>/dev/null }
is() { if [[ -n $2 && $2 == $3 ]]; then echo "ok   $1 = $2"; else echo "BAD  $1 = $2, expected $3"; bad=1; fi }

[[ -f $APP/Info.plist ]] || { echo "There is no app at $APP"; exit 1 }
ID=$(value $APP CFBundleIdentifier)
is "Watch app" "$(value $WATCH CFBundleIdentifier)" $ID.watchkitapp
is "watch face" "$(value $FACE CFBundleIdentifier)" $ID.watchkitapp.complications
is "iPhone app of the Watch app" "$(value $WATCH WKCompanionAppBundleIdentifier)" $ID
is "WKApplication" "$(value $WATCH WKApplication)" true
for key in CFBundleShortVersionString CFBundleVersion; do
  is "Watch app $key" "$(value $WATCH $key)" "$(value $APP $key)"
  is "watch face $key" "$(value $FACE $key)" "$(value $APP $key)"
done
is "oldest watchOS" "$(value $WATCH MinimumOSVersion)" 10.0
is "link" "$(value $WATCH CFBundleURLTypes:0:CFBundleURLSchemes:0)" nadi2-watch
for part in $WATCH $FACE; do
  # A simulator build keeps its groups in the program, and one without signing has none.
  group=$(LC_ALL=C grep -ao 'group\.com[a-z0-9.]*' $part/$(value $part CFBundleExecutable) | sort -u | head -1)
  [[ -z $group && $2 == unsigned ]] || is "group of ${part:t}" "$group" group.$ID
  for language in en ms; do [[ -f $part/$language.lproj/Localizable.strings ]] || { echo "BAD  ${part:t} has no texts in $language"; bad=1 }; done
done
exit $bad
