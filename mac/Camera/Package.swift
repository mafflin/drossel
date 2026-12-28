// swift-tools-version: 6.2
import PackageDescription

let package = Package(
    name: "Camera",
    platforms: [.macOS(.v14)],
    products: [
        .library(name: "Camera", targets: ["Camera"]),
        .library(name: "FakeCamera", targets: ["FakeCamera"]),
    ],
    targets: [
        .target(name: "Camera"),
        .target(name: "FakeCamera"),
        .testTarget(name: "CameraTests", dependencies: ["Camera", "FakeCamera"]),
    ]
)
