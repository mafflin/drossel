// swift-tools-version: 6.2
import PackageDescription

let package = Package(
    name: "Drossel",
    platforms: [.macOS(.v14)],
    dependencies: [.package(path: "../Camera")],
    targets: [
        .target(
            name: "DrosselCore",
            dependencies: [.product(name: "Camera", package: "Camera")]
        ),
        .testTarget(
            name: "DrosselCoreTests",
            dependencies: ["DrosselCore", .product(name: "FakeCamera", package: "Camera")]
        ),
    ]
)

// The rest can be tested on Linux, too.
#if os(macOS)
    package.targets.append(
        .executableTarget(
            name: "Drossel",
            dependencies: ["DrosselCore", .product(name: "Camera", package: "Camera")]))
#endif
