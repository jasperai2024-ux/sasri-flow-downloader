// swift-tools-version:5.9
import PackageDescription
let package = Package(
    name: "SaSriFlow",
    platforms: [.macOS(.v13)],
    targets: [.executableTarget(name: "SaSriFlow", path: "Sources/SaSriFlow")]
)
