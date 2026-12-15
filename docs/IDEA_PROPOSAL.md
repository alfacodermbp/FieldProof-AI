# FieldProof AI · See. Verify. Act.

**Productivity · Mayank Bhashkar Pathak · Rungta International Skills University**

## Round 1 submission text

A delivery note lists ten rolls. A storekeeper counts eight, photographs the carton and moves on. At sign-off the supervisor has a photo, a handwritten number and no clear link between them. Which carton needs a recount?

FieldProof AI turns an Android phone into a receiving checklist. Import a stock list, scan a label, photograph the evidence and confirm the physical count. The phone checks the quantity against the correct line, ranks open issues and retrieves the relevant receiving procedure. The supervisor gets a local report showing what was checked, what remains missing and what to do next.

**Innovation.** Inventory arithmetic belongs to deterministic rules. A local agent can recommend a second count, a clearer photo or a batch check. The inspector retains responsibility for quantities and damage. A language model is optional.

**Mobile relevance.** The phone is the scanner, evidence camera, procedure library and report generator. Staff can work in a loading bay with intermittent connectivity and review the result before the driver leaves.

**Feasibility.** The existing Android implementation combines CameraX, bundled ML Kit, Room and local full-text search. The synthetic acceptance case uses four products and 32 units. A rules-only path covers phones without model weights. Physical scan reliability and sustained performance still require field testing.

**Impact.** Small retailers, warehouses and delivery teams could reduce duplicate entry and find shortages before sign-off. Inventory managers could review exceptions with linked photos instead of reconstructing them from messages. These are hypotheses for a pilot.

## Commercial test

Start with independent retailers receiving repeat deliveries from a small supplier set. Offer a free single-device inspection workflow. Test a paid per-site plan for managed SOP versions, shared review and inventory-system integration. Those services are proposed. No customers, revenue or savings are claimed.

[Sortly documents offline mobile inventory and later sync](https://help.sortly.com/can-i-use-sortly-in-offline-mode). Offline entry alone is already available. The comparison to test is whether a local, procedure-linked exception report improves receiving decisions enough to justify switching or adding this tool.

For a paired pilot, give each operator two equivalent synthetic deliveries. Alternate which method goes first. Compare paper plus spreadsheet against FieldProof from opening the manifest through a reviewable report. Include setup time, independently score missed discrepancies and incorrect counts, and record missing photo links. Publish individual times and error counts alongside device and connectivity conditions. No timed human trial has been conducted.

## Provenance

[Repository](https://github.com/alfacodermbp/FieldProof-AI) history starts on 13 December 2026. An Android implementation already exists during the idea round. Disclose this history and AI assistance to the organiser. Follow the [round schedule and original-work rules](https://iqoobuilderscup.reskilll.com/terms/) and submit through Reskilll.
