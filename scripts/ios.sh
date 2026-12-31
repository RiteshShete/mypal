# Builds myPal on a Mac and opens it in a simulator.
# "expo run:ios" alone builds everything twice, for Intel and for Apple chips, and starts the simulator before the build.
# That took 82 minutes on GitHub's Intel Mac.
set -e
expo prebuild -p ios
# "-" signs it without an Apple account, which the widgets and the share screen need to exchange files with the app
printf 'ARCHS = %s\nCODE_SIGN_IDENTITY = -\n' "$(uname -m)" > ios/this-mac.xcconfig
XCODE_XCCONFIG_FILE="$PWD/ios/this-mac.xcconfig" expo run:ios --configuration Release --no-bundler --device generic --output ios/build
expo run:ios --configuration Release --no-bundler --binary ios/build/myPal.app
