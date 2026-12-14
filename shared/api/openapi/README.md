# App API description

`app-api.json` is a pinned copy of the OpenAPI description of the Nadi2 App API, the routes under
`/api/app` that the graphical apps use. The build generates the Kotlin client from this file (task
`:shared:api:generateAppApi`, output in `shared/api/build/generated/appApi`), so builds never need
the network. Do not edit the generated code; change the generator in
`build-logic/convention/src/main/kotlin/com/nadi2/client/buildlogic/openapi/` instead.

## Refreshing it

The server publishes the same document at `https://nadi2.com/api/app/openapi.json` once the App API
is switched on there. To pick up a newer version:

```sh
curl -fsS https://nadi2.com/api/app/openapi.json -o shared/api/openapi/app-api.json
./gradlew :shared:api:generateAppApi :shared:api:jvmTest
```

A development server on your machine serves it at `http://127.0.0.1:3100/api/app/openapi.json`. Routes without a JSON `200` answer, such as the browser sign-in redirect `GET /auth/authorize`, get no generated function.

Review the diff before committing. New routes and fields are safe; a removed or renamed field shows
up as a compile error in the code that used it.
