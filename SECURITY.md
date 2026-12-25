# Security policy

## Scope

MiniMax Bunny is an unofficial Android client for working with MiniMax Code
conversations on a computer through Remote Control. It is not an official
MiniMax product and is not supported by MiniMax.

The application talks to MiniMax cloud endpoints used by the desktop MiniMax Code
client (OAuth device flow on `account.minimax.io`, the cloud chat gateway on
`code.minimax.io`, Remote Control on `agent.minimax.io` and the answer streams
on `agent-stream.minimax.io`). Those
endpoints are not a documented public API and their behaviour can change at any
time. The project does not claim compatibility with future desktop or cloud
releases beyond what is verified by its tests.

## Reporting a vulnerability

Report suspected vulnerabilities privately through GitHub Security Advisories
(the "Report a vulnerability" button on the Security tab of the repository).
Please include:

1. the affected area (sign-in, cloud chat, Remote Control, local storage, build
   or release signing);
2. the exact steps or input that trigger the problem;
3. the observed effect and the expected one.

Do not open a public issue for a vulnerability before a fix exists.

## Known exposure and design boundaries

- The application requests only the `INTERNET` permission. It has no background
  services, no analytics, no advertising and no third-party service SDKs; the HTTP
  client is OkHttp.
- OAuth access and refresh tokens are stored only in the private `bunny_auth`
  SharedPreferences and are never logged. Tokens from the computer are never
  copied to the phone.
- Sign-in uses OAuth 2.0 Device Authorization Flow with PKCE S256. Login,
  password and confirmation code are entered by the user in the browser, never
  in the application.
- The MiniMax cloud gateway and Remote Control routes are undocumented and were
  taken from the observed behaviour of the desktop client. A future server or
  desktop change can break requests; the application shows an honest error
  instead of a fallback list or a fake success.
- Remote Control, projects, history, model catalog and model selection require
  a paired computer running MiniMax Code with Remote Control enabled.
- Release signing keys and passwords are kept outside the repository. The
  build reads them from an explicitly passed properties file or a local ignored
  `signing.properties`; `.gitignore` excludes `*.jks`, `*.keystore`,
  `signing.properties` and `keystore.properties`. Never commit signing material.
- Debug builds contain an internal Icon check diagnostics screen; release builds
  compile out its screen, route and string resources.

## Deployment guidance

Install release APKs only from the project GitHub Releases or from a build you
made yourself from reviewed sources. Verify the APK signature before installing
(`apksigner verify --print-certs`). Do not disable Android verification or
install builds from unknown sources.
