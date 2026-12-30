# MUNYAR AI — Free Workers AI gateway

This Worker uses the Cloudflare Workers AI binding and does not place model credentials in the Android app. Agent tool execution uses Cloudflare's open-source ai-utils package (Apache-2.0). The selected IBM Granite 4.0 H Micro model is Apache-2.0 and supports function calling.

## Endpoints
- GET /health — readiness and model metadata.
- POST /v1/chat — compatible with the current Android chat payload.
- POST /v1/agent/plan — returns a validated plan with pending steps; it does not execute actions.
- Chat can invoke a small allowlist of safe tools: calculator, word counter, and Wikipedia search.

## Model
Default: @cf/ibm-granite/granite-4.0-h-micro. Recheck Free-plan availability before deployment; never switch to a paid-only model.

## Deployment
1. Sign in to a Cloudflare account on the Free plan.
2. From this directory run npx wrangler login, then npx wrangler deploy.
3. Verify the Worker remains on Free and no paid billing is enabled.
4. Set ALLOWED_ORIGINS only to the actual browser app origins if needed.
5. Test health, chat, malformed input, and quota exhaustion.

A Cloudflare account connection is required to publish. Committing these files does not deploy the Worker.

## Free-tier policy
Workers AI documents a finite daily free Neuron allocation. This is not unlimited inference. The Worker never enables paid billing or upgrades automatically; when the provider quota is exhausted, requests must stop until it resets. A Cloudflare Rate Limiting binding also applies an approximate per-IP budget of 40 weighted units per 60 seconds (chat=4, plan=2). Cloudflare documents that these limits are approximate and local to each Cloudflare location, so this is abuse friction rather than a strict global quota. Recheck current model availability and pricing before release.

## Agent safety
The planner returns pending steps only. Chat tool calling is orchestrated by @cloudflare/ai-utils and restricted to calculator, word counter, and Wikipedia search with bounded recursive calls. It does not run arbitrary generated code or commands. Tool execution, Android permissions, per-user identity, durable quota enforcement, and approval records must be implemented before autonomous actions are advertised.
