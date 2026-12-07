# Terms and ownership

| Term              | Meaning                                                                                                         |
| ----------------- | --------------------------------------------------------------------------------------------------------------- |
| Schema            | Complete value type, stored identities, defaults, version, and validation; not a source or menu                 |
| Field reference   | A typed location bound to one exact schema; no read or write permission                                         |
| Form spec         | Immutable labels/layout/control declarations compiled for that schema                                           |
| Settings form     | A live retained presentation borrowing an actual editor                                                         |
| Draft             | Editable values and raw input under one editor/history owner                                                    |
| Candidate         | A complete validated submission captured from a particular draft                                                |
| Saved value       | A value attributed to a qualified source revision; not proof of current disk after an external change           |
| Active value      | A qualified publication in an actual runtime context                                                            |
| Startup selection | The actual bootstrap input supplied by its owner; saving does not replace it                                    |
| Subject           | One complete local value used by document-free controls or a preview                                            |
| Proposal          | A temporary gesture projection; it is not accepted state or a second draft                                      |
| Scope             | Lifetime, identity, and accounting boundary for presentation state and interactions                             |
| Managed host      | A re:form-owned native screen/controller with explicit child and final-close transitions                        |
| Borrowed mount    | A stable viewport whose outer screen and lifetime remain caller-owned                                           |
| Save              | Attempt conditional persistence and the owner's separate application/publication path                           |
| Apply saved       | Attempt the actual saved value's application without writing the source again                                   |
| Preview           | Inspect a captured proposal without implicitly committing its effects                                           |
| Upgrade           | Explicitly transform an admitted historical source to the current representation                                |
| Reconcile         | Observe actual source/journal state after uncertainty; no implicit write                                        |
| Resume            | A freshly authorized continuation of the same original operation                                                |
| Restore           | Conditional exact-byte restoration from a verified recovery point, with a backup of the displaced current bytes |

[Interface writing](interface-writing.md) owns action names and feedback. [Owners](owners.md), [editing](editing.md), [versioned configuration](versioned-configuration.md), and [components](components.md) own the detailed contracts.
