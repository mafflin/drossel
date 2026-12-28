import Camera
import FakeCamera
import Testing

@testable import DrosselCore

@MainActor
struct RemoteInspectorTests {
    @Test func `lists the settings with their values`() async throws {
        let live = try await LiveRemote()
        let inspector = RemoteInspector(live.session)
        try await waitUntil { live.now.whiteBalances != nil }
        #expect(
            inspector.rows.map { row in row.setting } == [
                .whiteBalance, .shutterSpeed, .aperture, .exposure, .iso, .selfTimer,
            ])
        #expect(
            inspector.rows.map { row in row.values.text }.prefix(3) == ["Auto", "1/80", "F4.5"])
        #expect(live.now.status?.exposureModeText == "M")
        await live.leave()
    }

    @Test func `the arrow keys choose a setting and change it`() async throws {
        let live = try await LiveRemote()
        let inspector = RemoteInspector(live.session)
        try await waitUntil { inspector.rows.contains { row in row.setting == .exposure } }
        inspector.moveSelection(by: -1)
        #expect(inspector.selected == .whiteBalance)
        for _ in 1...3 { inspector.moveSelection(by: 1) }
        #expect(inspector.selected == .exposure)
        let before = try #require(live.exposureStep)
        inspector.changeSelected(by: 1)
        #expect(live.exposureStep == before + 1)
        await live.leave()
    }

    @Test func `nothing changes beyond the last value`() async throws {
        let live = try await LiveRemote()
        let inspector = RemoteInspector(live.session)
        try await waitUntil { !inspector.rows.isEmpty }
        inspector.change(.selfTimer, by: 99)
        #expect(live.now.status?.selfTimer == 10)
        inspector.change(.selfTimer, by: 1)
        #expect(live.now.status?.selfTimer == 10)
        await live.leave()
    }

    @Test func `exposure and ISO can go back to their usual values`() async throws {
        let live = try await LiveRemote()
        let inspector = RemoteInspector(live.session)
        try await waitUntil { inspector.canChange(.iso) }
        inspector.change(.exposure(step: 3))
        inspector.change(.iso("400"))
        inspector.reset(.exposure)
        inspector.reset(.iso)
        #expect(live.exposureStep == 0)
        #expect(live.now.status?.iso == RemoteStatus.autoIso)
        #expect(!inspector.canReset(.aperture))
        await live.leave()
    }

    @Test func `settings are locked while the camera is busy`() async throws {
        let live = try await LiveRemote()
        let inspector = RemoteInspector(live.session)
        try await waitUntil { inspector.canChange(.iso) }
        live.session.takePhoto()
        #expect(!inspector.canChange(.iso))
        #expect(inspector.rows.contains { row in row.setting == .iso && row.isChangeable })
        await live.leave()
    }

    @Test func `the a5100 switches to videos, which have no self-timer`() async throws {
        let live = try await LiveRemote(.a5100)
        let inspector = RemoteInspector(live.session)
        try await waitUntil { inspector.canChange(.video) }
        inspector.switchShooting(to: .video)
        try await waitUntil { inspector.shootingRow?.current == .video }
        #expect(!inspector.rows.contains { row in row.setting == .selfTimer })
        await live.leave()
    }

    @Test(arguments: [(-4, "−1⅓"), (0, "0"), (2, "+⅔"), (6, "+2")])
    func `shows the exposure compensation like the camera`(step: Int, text: String) async throws {
        let live = try await LiveRemote()
        live.session.change(.exposure(step: step))
        #expect(SettingValues(.exposure, live.now)?.text == text)
        await live.leave()
    }
}
