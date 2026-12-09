# SAHFEE-ANDROID DEVELOPER & AGENT DIRECTIVES

> **Brand Name:** **Sahfee** (Android companion app: **Sahfee-Android**; never refer to the brand as `sahfee.tech`).  
> **Living Architecture Wiki:** Always read and keep [../sahfee/docs/WIKI.md](../sahfee/docs/WIKI.md) updated whenever architecture, API contracts, security flows, or UX trade-offs change.

## Non-Negotiable Rules
1. **API & Crypto Wire Parity with `../sahfee`:**
   - `SAHFEE:v1:` Ed25519 manifest canonicalization, 64-bit DCT `PerceptualHash`, `VisualDescriptorExtractor`, and `VaultCrypto` (HKDF-SHA256 + AES-256-GCM + `SHF1-...` Recovery Code) MUST stay byte-for-byte compatible with the web server (`../sahfee`).
2. **Respect Natural Mobile Camera & Gallery Behavior:**
   - Never force Multi-Shot Burst Capture. Support standard Gallery multi-select (up to 8 photos via `PickMultipleVisualMedia` or Android Share Sheet `ACTION_SEND_MULTIPLE`) gated by **1 Live Anchor Shot** (`POST /api/v1/proofs/batch`).
3. **Zero Accounts & Zero Web3 Jargon:**
   - Never expose crypto jargon ("wallet", "seed phrase", "NFT") in UI copy. Use "Recovery Code", "Encrypted Backup", "Live Anchor Shot", and "Authorized Agent".
4. **Cascading Privacy & Hash-Only Support:**
   - Always expose **Hash-Only Private Mode** and **Permanently Delete All My Data** (`POST /api/v1/proofs/erase`) cleanly separated from local device clearing.
5. **Update the Living Wiki:**
   - Before completing any feature or architectural change, update [../sahfee/docs/WIKI.md](../sahfee/docs/WIKI.md) so humans and AI agents understand both **why** and **how** Sahfee-Android operates.
