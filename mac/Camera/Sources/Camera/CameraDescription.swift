/// Only in the description of the remote control.
let remoteAddressField = "X_ScalarWebAPI_ActionList_URL"

/// Differs between cameras.
private let modelFields = ["friendlyName", "X_ModelName", "modelName"]

/// Where cameras describe themselves.
enum DescriptionPath {
    /// The only one that names the a6400. Also describes its remote control.
    static let device = "dd.xml"
    static let mediaServer = "DmsDescPush.xml"
    static let digitalImaging = "DigitalImagingDesc.xml"
    /// The remote control of the a5100.
    static let remoteControl = "scalarwebapi_dd.xml"
}

func findModel(_ description: XmlElement) -> String? {
    modelFields.lazy
        .compactMap { field in description.text(of: field) }
        .first { name in name.wholeMatch(of: /(ILCE|ILCA|ILME|DSC|NEX|SLT|ZV)-\w+/) != nil }
}
