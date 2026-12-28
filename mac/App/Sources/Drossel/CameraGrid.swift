import DrosselCore
import SwiftUI

/// Doesn't move with the cards, unlike their own coordinates.
private let gridSpace = "cameras"

/// The camera cards. Dragging one changes the order.
struct CameraGrid: View {
    let model: AppModel

    private static let gap: CGFloat = 16
    private static let columns = [GridItem(.adaptive(minimum: 210, maximum: 320), spacing: gap)]
    /// Shorter moves can be part of a click.
    private static let shortestDrag: CGFloat = 4

    @State private var slots: [SavedCamera.ID: CGRect] = [:]
    @State private var drag: CardDrag?
    /// Stays in front while it settles.
    @State private var frontId: SavedCamera.ID?
    /// Also ends when macOS interrupts the drag.
    @GestureState private var isPressed = false

    var body: some View {
        LazyVGrid(columns: Self.columns, spacing: Self.gap) {
            ForEach(model.store.cameras) { camera in card(camera) }
        }
        .coordinateSpace(.named(gridSpace))
        .onChange(of: isPressed) {
            if !isPressed { drag = nil }
        }
    }

    private func card(_ camera: SavedCamera) -> some View {
        let isDragged = drag?.id == camera.id
        let offset = drag?.offset(of: camera.id) ?? .zero
        return CameraCard(camera: camera, model: model)
            .modifier(Lift(isLifted: isDragged))
            .offset(offset)
            // The dragged one stays at the pointer without any delay.
            .animation(isDragged ? nil : .snappy, value: offset)
            // After the offset, so it's the place without dragging.
            .onGeometryChange(for: CGRect.self) { geometry in
                geometry.frame(in: .named(gridSpace))
            } action: { slot in
                slots[camera.id] = slot
            }
            .zIndex(frontId == camera.id ? 1 : 0)
            .gesture(dragging(camera))
    }

    private func dragging(_ camera: SavedCamera) -> some Gesture {
        DragGesture(minimumDistance: Self.shortestDrag, coordinateSpace: .named(gridSpace))
            .updating($isPressed) { _, isPressed, _ in isPressed = true }
            .onChanged { value in
                if drag == nil { lift(camera) }
                drag?.move(by: value.translation)
            }
            .onEnded { _ in drop() }
    }

    private func lift(_ camera: SavedCamera) {
        drag = CardDrag(camera.id, order: model.store.cameras.map(\.id), slots: slots)
        frontId = camera.id
    }

    private func drop() {
        guard let drag else { return }
        withAnimation(.snappy) {
            model.store.move(drag.id, toPlaceOf: drag.targetId)
            self.drag = nil
        }
    }
}

/// Makes a card look picked up.
private struct Lift: ViewModifier {
    let isLifted: Bool

    private static let scale = 1.03
    private static let shadowOpacity = 0.25
    private static let shadowRadius: CGFloat = 12
    private static let shadowDrop: CGFloat = 6

    func body(content: Content) -> some View {
        content
            .scaleEffect(isLifted ? Self.scale : 1)
            .shadow(
                color: .black.opacity(isLifted ? Self.shadowOpacity : 0),
                radius: Self.shadowRadius, y: Self.shadowDrop
            )
            .animation(.snappy, value: isLifted)
    }
}
