import SwiftUI
import WebKit

@main
struct ParkinsonVoicePOCApp: App {
    var body: some Scene {
        WindowGroup { ContentView() }
    }
}

struct ContentView: View {
    @State private var accessToken = ""
    @State private var message = "Use fictional information during testing."
    var body: some View {
        NavigationStack {
            VStack(spacing: 18) {
                Text("🩺").font(.system(size: 76))
                Text("AI Care Assistant").font(.title2).bold()
                SecureField("POC access token", text: $accessToken)
                    .textContentType(.password)
                    .textFieldStyle(.roundedBorder)
                Text(message).font(.footnote)
                Button("Test Cloudflare connection") {
                    Task { await testConnection() }
                }.buttonStyle(.borderedProminent)
                Spacer()
            }
            .padding()
            .navigationTitle("Parkinson Voice POC")
        }
    }
    @MainActor private func testConnection() async {
        guard !accessToken.isEmpty else { message = "Enter your access token."; return }
        guard let url = URL(string: "https://parkinson-voice-api.hareskhan.workers.dev/session") else { return }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("Bearer " + accessToken, forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = Data("{}".utf8)
        do {
            let (_, response) = try await URLSession.shared.data(for: request)
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            message = code == 200 ? "Temporary voice session created. Audio integration next." : "Session failed: HTTP \(code)"
        } catch { message = "Connection error: \(error.localizedDescription)" }
    }
}
