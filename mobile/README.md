# Backhaulin mobile app

The Expo app provides native iOS and Android workspaces for shippers, drivers,
dispatchers, and administrators. It connects to the existing Backhaulin server;
the mobile app does not replace the Spring Boot API or database.

## Run on a device

Install Node.js, then from this directory run:

```sh
npm install
npm start
```

Install Expo Go on a development phone and scan the QR code. You can also use
`npm run android` or `npm run ios` with a configured Android emulator or iOS
simulator. Use `npm run check` to run the TypeScript check.

At sign-in, enter the full server URL, such as `https://backhaulin.example.com`.
For local development on a phone, the server must be reachable from the phone;
`localhost` refers to the phone itself. The supplied Docker Compose setup binds
the app to localhost only, so it is not reachable over Wi-Fi by default. If you
configure a local server for LAN access, use a trusted network and follow the
mobile operating system's cleartext-traffic restrictions. Use HTTPS for remote
servers; production deployments must terminate TLS at the server or reverse
proxy.

Shippers can register in the app. Driver, dispatcher, and administrator
accounts must already exist in Backhaulin. Credentials are stored with the
operating system's secure storage. The app uses the server's HTTP Basic
authentication and CSRF token endpoints. Dispatchers can review loads, review
suggested matches, and create offers; offer creation is rechecked by the
server, and route-access evidence is not independently verified.

The mobile app preserves the platform's safety constraints: load declarations
are required before posting, dispatcher rejection requires a reason, and
driver availability is self-reported. It does not certify Chain of
Responsibility compliance, fatigue status, or route access.
