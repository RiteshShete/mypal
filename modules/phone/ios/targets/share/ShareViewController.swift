import UIKit
import UniformTypeIdentifiers

/// "myPal" in the share menu: keeps what was shared, says so, and closes. TypeScript files it when myPal next runs.
final class ShareViewController: UIViewController {
  override func viewDidLoad() {
    super.viewDidLoad()
    Task {
      let (message, symbol) = await save()
      show(message, symbol)
      UIAccessibility.post(notification: .announcement, argument: message)
      try? await Task.sleep(for: .seconds(UIAccessibility.isVoiceOverRunning ? 3 : 1.2))
      await extensionContext?.completeRequest(returningItems: nil)
    }
  }

  private func save() async -> (String, String) {
    var texts: [String] = [], links: [String] = [], said: [String] = []
    for item in extensionContext?.inputItems as? [NSExtensionItem] ?? [] {
      if let text = item.attributedContentText?.string { said.append(text) }
      for file in item.attachments ?? [] {
        if file.hasItemConformingToTypeIdentifier(UTType.url.identifier), !file.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) {
          if let link = try? await file.loadItem(forTypeIdentifier: UTType.url.identifier) as? URL { links.append(link.absoluteString) }
        } else if file.hasItemConformingToTypeIdentifier(UTType.plainText.identifier) {
          let text = try? await file.loadItem(forTypeIdentifier: UTType.plainText.identifier)
          if let text = text as? String { texts.append(text) }
          else if let file = text as? URL, let text = try? String(contentsOf: file, encoding: .utf8) { texts.append(text) }
        }
      }
    }
    if texts.isEmpty && links.isEmpty && said.isEmpty { return ("Nothing to save. myPal takes links and text", "exclamationmark.circle") }
    // without the App Group the app would never see the file, so don't say it was saved
    guard Shared.group != nil, (try? Shared.leave(["type": "share", "texts": texts, "links": links, "said": said])) != nil else {
      return ("Could not save", "exclamationmark.circle")
    }
    return ("Saved to myPal", "checkmark.circle.fill")
  }

  private func show(_ message: String, _ symbol: String) {
    let icon = UIImageView(image: UIImage(systemName: symbol, withConfiguration: UIImage.SymbolConfiguration(textStyle: .title1)))
    icon.tintColor = .label
    let label = UILabel()
    label.text = message
    label.font = .preferredFont(forTextStyle: .headline)
    label.adjustsFontForContentSizeCategory = true
    label.numberOfLines = 0
    label.textAlignment = .center
    let stack = UIStackView(arrangedSubviews: [icon, label])
    stack.axis = .vertical
    stack.alignment = .center
    stack.spacing = 12
    stack.isLayoutMarginsRelativeArrangement = true
    stack.layoutMargins = UIEdgeInsets(top: 24, left: 24, bottom: 24, right: 24)
    stack.backgroundColor = .secondarySystemBackground
    stack.layer.cornerRadius = 20
    stack.translatesAutoresizingMaskIntoConstraints = false
    view.addSubview(stack)
    NSLayoutConstraint.activate([
      stack.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      stack.centerYAnchor.constraint(equalTo: view.centerYAnchor),
      stack.widthAnchor.constraint(lessThanOrEqualTo: view.widthAnchor, constant: -48),
    ])
  }
}
