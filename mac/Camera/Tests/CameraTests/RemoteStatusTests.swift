import Camera
import FakeCamera
import Testing

struct RemoteStatusTests {
    private let fake = FakeRemote(.a6400)
    private let a5100 = FakeRemote(.a5100)

    @Test func `reads the a6400's status`() async throws {
        let status = try await connect(fake).status()
        #expect(status.isIdle)
        #expect(status.focus == Focus.none)
        #expect(status.exposureMode == ExposureMode.manual.rawValue)
        #expect(status.aperture == "4.5")
        #expect(status.shutterSpeed == "1/80")
        #expect(status.iso == RemoteStatus.autoIso)
        #expect(status.selfTimerChoices == [0, 2, 5, 10])
        #expect(status.exposureCompensation?.steps == -15...15)
        #expect(!status.shutterSpeedChoices.contains("BULB"))
        #expect(status.canFocus && status.canSetBurst && !status.canSetVideo)
        #expect(!status.lacksValues)
    }

    @Test func `reads the a5100's status, which has less`() async throws {
        let status = try await connect(a5100).status()
        #expect(status.focus == nil)
        #expect(status.isBurst == nil)
        #expect(status.canSetVideo && !status.canFocus && !status.canSetWhiteBalance)
    }

    @Test func `notices when the camera has focused on a moving subject`() async throws {
        let remote = try await connect(fake)
        fake.state.values.use { values in
            values.status.replace(
                "Not Focusing", with: "Focused With Following Subject Movement")
        }
        #expect(try await remote.status().focus == .focused)
    }

    @Test func `says if the camera hasn't sent all values yet`() async throws {
        let remote = try await connect(fake)
        fake.state.leaveOut("isoSpeedRate")
        #expect(try await remote.status().lacksValues)
    }

    @Test func `doesn't wait for the aperture of a lens that never reports it`() async throws {
        let remote = try await connect(fake)
        fake.state.values.use { values in values.status.replace(#""4.5""#, with: #""--""#) }
        let status = try await remote.status()
        #expect(status.aperture == nil)
        #expect(!status.lacksValues)
    }

    @Test func `accepts numbers as texts, and texts as numbers`() async throws {
        let remote = try await connect(fake)
        fake.state.values.use { values in
            values.status.replace(#""4.5""#, with: "4.5")
            values.status.replace(
                #""maxExposureCompensation":15"#, with: #""maxExposureCompensation":"15""#)
        }
        let status = try await remote.status()
        #expect(status.aperture == "4.5")
        #expect(status.exposureCompensation?.steps == -15...15)
    }

    @Test func `always sends the fields of a request in the same order`() async throws {
        _ = try await connect(fake)
        #expect(!fake.bodies.isEmpty)
        #expect(fake.bodies.allSatisfy { body in body.hasPrefix(#"{"id":1,"method":"#) })
    }

    @Test func `lists the white balances that need nothing else`() async throws {
        let balances = try await connect(fake).whiteBalances()
        #expect(balances.count == 10)
        #expect(balances.first == .auto)
    }

    @Test func `sends settings`() async throws {
        let remote = try await connect(fake)
        try await remote.setShutterSpeed("2\"")
        try await remote.setAperture("8.0")
        try await remote.setIso("400")
        try await remote.setExposureCompensation(-4)
        try await remote.setSelfTimer(5)
        try await remote.setWhiteBalance(.flash)
        try await remote.setBurst(isOn: true)
        let status = try await remote.status()
        #expect(status.shutterSpeed == "2\"")
        #expect(status.aperture == "8.0")
        #expect(status.iso == "400")
        #expect(status.exposureCompensation?.step == -4)
        #expect(status.whiteBalance == WhiteBalance.flash.rawValue)
        #expect(status.isBurst == true && status.isContinuous)
        #expect(fake.bodies.contains { body in body.contains(#"["Flash",false,-1]"#) })
        #expect(
            fake.bodies.contains { body in body.contains(#"[{"contShootingMode":"Continuous"}]"#) })
    }

    @Test func `asks for an older status if the camera doesn't know the newest`() async throws {
        let recorded = fake.state.values.use { values in values.status }
        fake.answer(CameraFunction.getStatus) { attempt in
            attempt == 1 ? FakeRemote.error(FakeRemote.noSuchVersion) : recorded
        }
        let remote = try await connect(fake)
        _ = try await remote.status()
        let versions = fake.bodies.suffix(2).map { body in body.contains(#""version":"1.1""#) }
        #expect(versions == [false, true])
    }

    @Test func `starts and stops a recording`() async throws {
        let remote = try await connect(a5100)
        try await remote.setVideoMode(isOn: true)
        #expect(try await remote.status().isVideo)
        try await remote.startVideo()
        #expect(try await remote.status().isRecording)
        try await remote.stopVideo()
        #expect(try await remote.status().isIdle)
    }

    @Test func `repeats the end of a video if its reply gets lost, but not the start`() async throws
    {
        let remote = try await connect(fake)
        fake.state.show(isVideo: true)
        fake.lose { function, attempt in function.hasSuffix("MovieRec") && attempt == 1 }
        await #expect(performing: { try await remote.startVideo() }, throws: isUnreachable)
        #expect(fake.count(CameraFunction.startVideo) == 1)
        // The camera had heard it the first time.
        await #expect(performing: { try await remote.stopVideo() }, throws: isDeclined)
        #expect(fake.count(CameraFunction.stopVideo) == 2)
    }
}
