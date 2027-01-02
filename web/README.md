# Saha AI Web — interface preview

This is the same HTML, CSS and JavaScript source as the clickable design prototype. Run locally:

    python3 -m http.server 8080 --directory web

Then open http://localhost:8080. No dependencies or accounts are required for this design preview. It simulates the mandatory sign-in flow but **does not implement authentication or collect credentials**. Browser chat uses temporary deterministic sample actions only; no language model, provider, durable user storage or alarm is connected. Do not deploy this as a production authentication boundary. The official Android APK link offers an explicit download; it does not auto-install.

The design has light and dark modes, responsive sidebar navigation, dated notes with full-detail views, shopping, reminders, dashboard and connection setup previews. Theme preference alone is saved locally. Actual account data, model credentials and deployment configuration remain separate. Native Android uses the equivalent design language, not this HTML runtime.

Next: implement production authentication/session isolation, per-user data storage and explicit model/provider routing; verify both managed and independent configurations before a production launch.
