import DrosselCore

extension ConnectionProblem {
    var title: String { titleKey.text }

    /// What helps.
    var advice: String { adviceKey.text }

    private var titleKey: ProblemText {
        switch self {
        case .noPassword: .noPasswordTitle
        case .wifiIsOff: .wifiIsOffTitle
        case .cameraIsMissing: .cameraIsMissingTitle
        case .cannotJoin: .cannotJoinTitle
        case .noAddress: .noAddressTitle
        case .noAnswer: .noAnswerTitle
        case .localNetworkIsBlocked: .localNetworkIsBlockedTitle
        case .badReply: .badReplyTitle
        case .noLiveView: .noLiveViewTitle
        case .wrongMode: .wrongModeTitle
        case .smallCopies: .smallCopiesTitle
        case .disconnected: .disconnectedTitle
        case .remoteControlIsOpen: .remoteControlIsOpenTitle
        }
    }

    private var adviceKey: ProblemText {
        switch self {
        case .noPassword: .noPasswordAdvice
        case .wifiIsOff: .wifiIsOffAdvice
        case .cameraIsMissing: .cameraIsMissingAdvice
        case .cannotJoin: .cannotJoinAdvice
        case .noAddress: .noAddressAdvice
        case .noAnswer: .noAnswerAdvice
        case .localNetworkIsBlocked: .localNetworkIsBlockedAdvice
        case .badReply: .badReplyAdvice
        case .noLiveView: .noLiveViewAdvice
        case .wrongMode: .wrongModeAdvice
        case .smallCopies: .smallCopiesAdvice
        case .disconnected: .disconnectedAdvice
        case .remoteControlIsOpen: .remoteControlIsOpenAdvice
        }
    }
}
