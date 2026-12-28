import Camera

extension RemoteStatus {
    /// Keeps values that the camera leaves out for now, for example during a burst.
    func fillingGaps(from last: RemoteStatus?) -> RemoteStatus {
        var filled = self
        filled.selfTimer = selfTimer(after: last)
        guard let last else { return filled }
        filled.whiteBalance = whiteBalance ?? last.whiteBalance
        filled.exposureCompensation = exposure(after: last.exposureCompensation)

        // A busy camera sends empty lists. Other modes have other choices.
        let isSameExposureMode = exposureMode == nil || exposureMode == last.exposureMode
        guard isSameExposureMode && isVideo == last.isVideo else { return filled }
        if apertureChoices.isEmpty { filled.apertureChoices = last.apertureChoices }
        if shutterSpeedChoices.isEmpty { filled.shutterSpeedChoices = last.shutterSpeedChoices }
        if isoChoices.isEmpty { filled.isoChoices = last.isoChoices }
        return filled
    }

    private func selfTimer(after last: RemoteStatus?) -> Int? {
        if isBurst != true { return selfTimer ?? last?.selfTimer }
        // Bursts have no self-timer.
        return last?.selfTimer == nil ? nil : Self.timerOff
    }

    private func exposure(after last: ExposureCompensation?) -> ExposureCompensation? {
        guard var kept = last, exposureCompensation?.canChange != true else {
            return exposureCompensation
        }
        kept.step = exposureCompensation?.step ?? kept.step
        kept.canChange = false
        return kept
    }
}
