import DrosselCore
import Testing

private let wifiName = testWifiName

@MainActor
struct WifiFormTests {
    private let wifi = FakeWifi()
    private let location = FakeLocation(answer: true)
    private let store = emptyStore()

    @Test func `only shows cameras`() async {
        wifi.state.use { state in state.nearby = ["Home", wifiName, wifiName] }
        let form = newForm()
        await form.start()
        #expect(form.step == .found(wifiNames: [wifiName]))
    }

    @Test func `says if no camera is nearby`() async {
        wifi.state.use { state in state.nearby = ["Home"] }
        let form = newForm()
        await form.start()
        #expect(form.step == .nothingFound)
    }

    @Test func `lets the user type without Location access`() async {
        location.answer = false
        let form = newForm()
        await form.start()
        #expect(form.step == .manual)
    }

    @Test func `search doesn't interrupt typing`() async throws {
        location.answer = nil
        wifi.state.use { state in state.nearby = [wifiName] }
        let form = newForm()
        let search = Task { await form.start() }
        try await waitUntil { location.wasAsked }
        form.enterManually()
        location.answer = true
        await search.value
        #expect(form.step == .manual)
    }

    @Test func `adds the chosen camera`() async {
        let passwords = FakePasswords()
        let store = emptyStore(passwords)
        let form = WifiForm(store: store, wifi: wifi, location: location)
        form.choose(wifiName)
        form.password = " password \nsecond\nthird"
        #expect(form.canSave)
        #expect(await form.save())
        #expect(store.cameras.map(\.wifiName) == [wifiName])
        #expect(passwords.all == [wifiName: "password"])
    }

    @Test(arguments: ["short", "pässword", String(repeating: "x", count: 64)])
    func `refuses passwords that Wi-Fi doesn't allow`(password: String) {
        let form = newForm()
        form.choose(wifiName)
        form.password = password
        #expect(!form.canSave)
    }

    @Test func `fills in the saved details`() async throws {
        try await store.add(wifiName: wifiName, password: "password")
        let form = WifiForm(
            camera: store.cameras.first, store: store, wifi: wifi, location: location)
        await form.start()
        #expect(form.step == .manual)
        #expect(form.wifiName == wifiName)
        #expect(form.password == "password")
    }

    @Test func `reports a password that can't be saved`() async {
        let lockedStore = emptyStore(FakePasswords(isLocked: true))
        let form = WifiForm(store: lockedStore, wifi: wifi, location: location)
        form.choose(wifiName)
        form.password = "password"
        #expect(await !form.save())
        #expect(form.hasFailed)
        #expect(lockedStore.cameras.isEmpty)
    }

    @Test func `a successful retry clears the problem`() async {
        let passwords = FakePasswords(isLocked: true)
        let form = WifiForm(store: emptyStore(passwords), wifi: wifi, location: location)
        form.choose(wifiName)
        form.password = "password"
        #expect(await !form.save())
        passwords.isLocked.use { isLocked in isLocked = false }
        #expect(await form.save())
        #expect(!form.hasFailed)
    }

    private func newForm() -> WifiForm {
        WifiForm(store: store, wifi: wifi, location: location)
    }
}
