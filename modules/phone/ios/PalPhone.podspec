Pod::Spec.new do |s|
  s.name = 'PalPhone'
  s.version = '1.0.0'
  s.summary = 'What only the iPhone can do for myPal: reminders, widgets and shared files'
  s.author = 'Ritesh Shete'
  s.homepage = 'https://github.com/RiteshShete/mypal'
  s.license = 'MIT'
  s.source = { git: '' }
  s.platforms = { ios: '16.4' }
  s.swift_version = '5.9'
  s.static_framework = true
  s.dependency 'ExpoModulesCore'
  # targets/_shared is also compiled into the widgets and the share screen; the rest of targets/ is theirs alone
  s.source_files = '*.swift', 'targets/_shared/*.swift'
  s.pod_target_xcconfig = { 'DEFINES_MODULE' => 'YES' }
end
