# Supported API surface

## Availability

Public **0.4.2** supplies native settings workspaces, typed forms and extensions, owner-aware review, commands, scoped components, previews, and native source bindings. The **0.5 development line** retains that baseline and adds custom-JSON draft commands, original-owner gestures, controlled text, neutral parameter/time/curve models, and optional lane/point/transport components.

Use a matching release tag or exact immutable development artifact. Available source, compiled APIs, native qualification, and public release are separate states. [Verification](verification.md) records measured scope and unresolved limits; [the catalog](component-catalog.md) maps components to their bindings.

## Supported targets

| Minecraft | Java | NeoForge                | Fabric                                             |
| --------- | ---- | ----------------------- | -------------------------------------------------- |
| 1.21.1    | 21   | Combined native product | Combined native product with remapped game adapter |
| 26.3      | 25   | Combined native product | Combined native product                            |

The [target matrix](platform-targets.md) owns exact pins and output identities. Loading the library is separate from admitting client, server, optional-provider, and application capabilities.

## Configuration and owner services

| Capability               | Contract                                                                                                           |
| ------------------------ | ------------------------------------------------------------------------------------------------------------------ |
| Definitions and decoding | Original `ValueType`, codec, structural shape, defaults, domains, and complete validation                          |
| Editing and history      | Exact invalid/raw drafts, stable collection rows, bounded meaningful Undo/Redo, guarded source/currentness         |
| Storage and publication  | Explicit admitted bindings and formats, source revisions, persistence outcomes, independent effective observations |
| Review and recovery      | Captured inputs, exact conditional submission, retained partial/failed/unknown outcomes, explicit reconciliation   |
| Operations and batches   | Named work, complete-vector preflight, declared dependencies, progress, cancellation requests, and separate drain  |
| Native bindings          | Local files, registered settings, native Controls, server policies, unsaved creation contexts, and command origins |

Applications keep their paths, schemas, serializers, authority, effect timing, domain compilation, and runtime generations. No menu grants server authority, and no Save receipt alone confirms application.

## Declared direct-field packet

Generated forms use their declared `ValueShape` and original draft/codec. The library does not infer a writable structure from an arbitrary serializer.

| Family                                           | Supported behavior                                                                              | Boundary                                                                                                                         |
| ------------------------------------------------ | ----------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------- |
| Scalars, choices, and references                 | Canonical input, exact numeric/choice presentation, original validation, explicit selection     | Domain holes, units, sentinels, and unavailable sources retain their declarations                                                |
| Recursive objects and mapped leaves              | Declared recursive children, mapped typed values, stable paths, invalid input, original history | Authors provide finite shapes, codecs, snapshot policies, and bounds                                                             |
| Lists, maps, and sets                            | Insert/copy/move, key/value editing, duplicate diagnostics, retained row identity               | Size, uniqueness, and complete validation remain definition-owned                                                                |
| Optional, nullable, defaulted, and tagged values | Distinct presence/default/override meanings and retained inactive input                         | Local defaults do not certify inherited running-server policy; original codecs define storage meaning                            |
| Dedicated exact-type editors                     | Explicit factory over the original field type and guarded services                              | A matching caption or Java class alone does not establish type/owner compatibility                                               |
| Opaque custom JSON, 0.5                          | Explicit adapter over the original custom draft, codec, history, and Save path                  | 2–16 visible lines; command/native input allowance of 32,768 UTF-16 code units, subject to separately declared draft/JSON limits |

Unsupported custom values retain their data and expose an unavailable editor until a suitable adapter or dedicated editor is supplied. [Editing](editing.md), [field composition](components.md#composed-form-fields), and [custom JSON](scoped-state.md#custom-json-input) own the detailed contracts. Finite examples do not prove every nesting, registry-specific codec, or inherited-policy combination.

## Components and interaction

| Capability                        | Binding                                                                                                                                    |
| --------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| Framework settings workspace      | One retained editor and save path per document, shared Home/navigation/task views                                                          |
| Caller-owned native screen        | Explicit screen/thread/context/lifetime with `ClientUiMount`; no dummy document                                                            |
| Layout and themes                 | Authored order, measured rows/grids, semantic roles, wrapping/stacking, clips, and retained viewport/focus                                 |
| Content and controls              | Text, status, actions, choices, query input, toggles, sliders, disclosure, canonical field parts                                           |
| State and commands                | Bounded scoped cells, declared cached reads, current availability, identified commands and outcomes                                        |
| Gestures and controlled text, 0.5 | Local proposals and exact buffers over the original guarded command; no implicit Save/Apply                                                |
| Inspection and previews           | Bounded read-only captures, explicit preparation, retained native-use accounting, and retirement                                           |
| Lane and transport controls, 0.5  | Original IDs, stamped cached inputs, complete point commands, explicit window/target mapping, independent requested/processed observations |

The [component catalog](component-catalog.md), [components](components.md), [composition](composition.md), and [scoped state](scoped-state.md) own authoring details. Native screens can serve in-game tasks. General HUD/world-space hosts, a visual UI designer, and code generation are not supplied.

## Retained neutral contracts

| Utility        | Contract and bounds                                                                                                                                            |
| -------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `Parameter<T>` | Exact declaration ID of at most 255 admitted characters; original type, frozen round-trippable default, explicit interpolation capabilities                    |
| `ExactTime`    | Rational unit/axis coordinates with 128-bit supplied/result magnitude bounds; explicit frame-rate conversion and exact integer admission                       |
| `TimeCurve`    | At most 4,096 finite ordered unique keys; Step, Linear, cubic Smooth, and admitted positive-endpoint Log interpolation                                         |
| `TimeLane`     | Stable original key IDs, finite measured projection, full visible/hit counts, at most 64 retained hit candidates per page, traversal, and representable reveal |

Equal IDs and coordinates confer no read/edit authority. Empty/before-first curve evaluation is unavailable. Invalid units, axes, bounds, codecs, budgets, and unrepresentable operations refuse rather than rounding or changing meaning. These utilities create no clock, document, history, persistence, or application evaluator.

## Qualification and delivery

Current evidence covers model/codec tests, independently packaged APIs, four native classpaths, and versioned isolated native journeys. Preserve each journey's exact scope when carrying unchanged code into another artifact. [Verification](verification.md) distinguishes model tests, native callbacks, native processes, source persistence, and physical or optical claims.

Release delivery requires exact-source checks, supported-target packaging, clean reproduction, configured security gates, hosted artifact agreement, and verified public downloads/resolution. Application integration and deployment remain distinct from a library release. [Publishing](../publishing.md) owns that procedure.

Future design proposals are reference material. They do not add a remote administration framework, expression engine, universal workspace, or another implementation programme to the supported packet.
