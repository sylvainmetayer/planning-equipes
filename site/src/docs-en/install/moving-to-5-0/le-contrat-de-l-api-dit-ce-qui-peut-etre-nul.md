---
ordre: 80
---

### The API contract says what may be null

The application answers exactly as it did in 4.x: it is its description, `/q/openapi` and [`openapi.json`](repo:docs/schema/openapi.json), that becomes exact on two points, whether a field is there and whether it holds `null`.

- **Before (4.x)**: the contract declared nearly every field optional and no `null` at all. A client generated from it still received `null` in fields announced as a string, a number or an object (a date not set yet, the code of a location, a staff member's e-mail), and a response validation tool reported them as violations.
- **After (5.0)**: a response field is declared `required` when it is always written, and its type admits `null` (`"type": ["string", "null"]`, or `anyOf` with `{"type": "null"}` for an object) when it may hold it. A field the server leaves out instead of writing `null` stays optional and carries `x-absent-when-null`. In a request body, `required` keeps its meaning: the server refuses the request without that field.
- **What you do**: if you generate a client from the contract, generate it again and recompile what reads it. Fields that became required are read without a presence test; those that admit `null` need the test the type did not ask for until now. If you call the API without a generated client, you have nothing to change.
