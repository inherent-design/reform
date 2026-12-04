# Setting facts

Setting facts explain where a setting applies, when a saved choice takes effect, and whether action is needed. They supplement the existing purpose and control. They do not change a field's codec, draft, history, permissions, save operation, or runtime application.

## Declare facts from the owner

Use `ClientEntryFacts` for a bounded immutable observation. Each `Fact` has a `ClientEntryMetadata.Kind`, an optional decorative `Icon`, visible text, and help. `applicability(...)` and `application(...)` supply translated standard labels; owners can supply translated `Component` values for precise explanations and context. A fact list admits at most 16 facts and 16,384 characters including its optional status. Exact duplicate facts retain their first authored position.

```java
var facts = new ClientEntryFacts(
    List.of(
        ClientEntryFacts.applicability(
            ClientEntryFacts.Applicability.CLIENT,
            Component.translatable("example.settings.client_help")),
        ClientEntryFacts.application(
            ClientEntryFacts.Application.MINECRAFT_RESTART,
            Component.translatable("example.settings.restart_help"))));

var decorated = form.withEntryFacts(Map.of(enabledPath, facts));
```

`ClientForm.withEntryFacts(map)` and `SettingsScreen.withEntryFacts(map)` attach static declarations before activation. Navigation aliases retain them. Paths must identify actual declared fields; collection and optional fields remain supported. Structured declarations have one owner per field. An explicit structured declaration supersedes that field's older text-only metadata in the native row; it does not mutate the original metadata object.

For live status, use `FormEntryFacts.of(definition, paths, (path, editorView) -> facts)`. Attach it directly with `SettingsScreen.withEntryFacts(binding)` or alongside the existing owner Information provider:

This fragment assumes an existing `ClientFormOptions<T>` named `existingOptions` and the owner's callbacks. Use the returned options when constructing the form.

```java
var information = FormInformation.of(definition, this::describeInformation)
    .withEntryFacts(FormEntryFacts.of(
        definition, Set.of(enabledPath), this::describeSettingFacts));

var optionsWithFacts = existingOptions.withInformation(ignored -> Optional.of(information));
```

The callback runs on the native owner thread during initialization or ticks, outside rendering, searching, tooltips, and narration. It receives the actual editor's immutable cached view. Read that view and already-published owner observations. Do not perform IO, validate the whole configuration, invoke application, or enter another writer. Keep work bounded; this is an observation callback, not an asynchronous task launcher. Equal facts do not request a new layout.

Reflow, hover, keyboard narration, and opening Information reuse the cached observation. An explicit Information capture still checks its actual field target and READ permission. A stale capture refuses rather than combining different editor revisions. Withdrawing READ access clears live facts. A provider exception retains its original cause through `SettingsScreen.entryFactsFailure(path)` and produces a persistent local failure line. It does not become a validation issue, rewrite a value, or make an otherwise valid draft unsavable. A failed callback is not repeated for the same editor view; correct its owner and reopen, or refresh through a genuinely changed owner view.

## Keep meanings separate

- Applicability describes physical installations: client, server, both, or dedicated server only. It does not grant logical gameplay authority, synchronize files, or authorize remote editing. An integrated server is still a server simulation.
- Editing context identifies installation defaults, a named world, or an authorized policy. Explain a uniform context once in the document or workspace. Add a field-level qualification only for a real mixed context. A world is not another execution side.
- Application describes an owner-confirmed immediate effect or a future requirement: reload the owning mod, reopen the view, join, reopen a world/server, restart Minecraft, restart affected installations, or create new worlds. Unknown and mixed requirements have explicit labels. Never infer a requirement from `OWNER_MANAGED`, a filename, or translated copy.
- Status describes actual requested, saved, startup, and running observations. Save is separate from Apply and Verify. An unavailable observation remains unavailable; a saved choice does not establish a running value.

`Status(state, text, details)` provides one persistent field-local line and its longer explanation. `FAILED` alone uses error styling. Pending application, unavailable dependencies, deliberate Off, read-only policy, and unknown state use ordinary supporting text. The state is descriptive; the original owner still admits editing and writes. A failed optional adaptation must not prevent an authorized explicit opt-out.

Use concrete outcomes such as “Saved Off; still running On. Restart Minecraft to finish.” only when the owner actually observed each part. Otherwise say what is unknown. Keep essential restrictions, including **New worlds only**, **Read only**, and a useful failure/recovery message, in visible text. Put long version, prerequisite, and boundary details in Information. A startup failure that prevents the screen opening belongs to its loader, log, or report; a field label cannot recover that launch.

## Native presentation

**Quiet labels** is the default. Facts appear beneath the purpose/control row, with small native icons and visible words. **Labeled facts** adds short captions such as “Applies to” and “Takes effect” to those same observations. Both retain authored order, native font size, supporting contrast, and measured wrapping. Icons supplement text and may be omitted at very narrow widths. Facts are read-only focus targets, not toggles.

The [pixel icon catalog](icons.md) keeps setting symbols within an 8×8 box and provides separately sized action/source artwork. Fact glyphs retain their existing gutter and never replace the application's actual item or fluid artwork.

Hover and keyboard focus expose the same explanation used by narration and Information. Neither action selects or refreshes an Information subject. Explicit Information keeps its existing sidebar, compact-screen presentation, focus return, and retirement behavior. Routine facts do not create a second expanded inspector beneath the field.

Choose a mode under **Document actions… → Setting fact labels**. This is a physical-client library preference, separate from every application's configuration. Opening settings reads the bounded file on the existing worker pool and does not create it. An explicit selection saves `config/reform-client-presentation.txt` under the actual loader's configuration directory. The file records only its format and the fact-label mode.

Preference writes use the existing checked local-file primitive. Invalid, oversized, linked, or externally changed files are retained. An unconfirmed save keeps the prior mode and requires checking the file and choosing **Reload presentation preference** before saving again. The mode does not alter any setting value or application timing. Library preference failures remain visible in settings; they do not invalidate application drafts.

## Examples and qualification

The independently packaged platform example provides the `setting-facts` scene. Its actual staged-file owner exercises draft/save separation, fact-provider failure, presentation persistence, focus, Information, reflow, and retirement. Its side, world-policy, and missing-provider labels are explicitly illustrative declarations; they do not certify a remote policy, installed integration, or startup effect. Native execution and measured limits belong in [verification](verification.md).

Existing `ClientEntryMetadata(List<Fact>)`, its two-component `Fact`, and public options/Information records retain their constructors and record patterns. Text-only callers need no rewrite. The structured APIs are additive; applications that call them must declare their actual API minimum and separately admit any exact private candidate under the [runtime admission policy](runtime-admission.md).
