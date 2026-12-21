# Age-Gated External Video Service Integration

**Status:** BLOCKED — age eligibility. No implementation or access automation.

## Requested outcome
The wider creator workflow requested a free-tier external video-generation integration with a mandatory user confirmation before any upload.

## Safety and eligibility gate

- The requested external service has an 18+ eligibility requirement.
- This project must not bypass age requirements, identity checks, or service safeguards.
- No login automation, account connection, upload, API calls, browser control, or service-specific workflow is implemented while the user is not age-eligible.
- No attempt is made to discover alternate endpoints, unofficial clients, or ways around the eligibility requirement.

## Future design constraint

If and when the user is eligible and the service permits the intended integration, any future implementation must:

1. Prepare a local draft only.
2. Show the exact files and destination before upload.
3. Require a fresh, explicit confirmation for every upload.
4. Never upload automatically from a background worker.
5. Use only an officially supported free tier; no paid API or new plugin without separate permission.

## Current status

- Service integration: NOT IMPLEMENTED.
- Upload confirmation UI for this service: NOT IMPLEMENTED.
- Age-gate bypass: prohibited and not attempted.
