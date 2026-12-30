# Makes the Xcode project for Checks.swift. It stands apart from the app, so it tests exactly the app that was built.
require 'xcodeproj'

project = Xcodeproj::Project.new(File.join(ARGV[0], 'Checks.xcodeproj'))
target = project.new_target(:ui_test_bundle, 'Checks', :ios, '17.0')
target.add_file_references([project.new_file(File.join(__dir__, 'Checks.swift'))])
target.build_configurations.each do |configuration|
  configuration.build_settings.update('PRODUCT_NAME' => 'Checks', 'PRODUCT_BUNDLE_IDENTIFIER' => 'com.riteshshete.mypal.checks', 'GENERATE_INFOPLIST_FILE' => 'YES', 'SWIFT_VERSION' => '5.0', 'CODE_SIGN_IDENTITY' => '-')
end
project.save
scheme = Xcodeproj::XCScheme.new
scheme.configure_with_targets(nil, target)
scheme.save_as(project.path, 'Checks')
