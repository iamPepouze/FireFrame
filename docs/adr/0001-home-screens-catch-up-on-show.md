# The two home screens catch up when shown; no change signal

The App screen and the Overlay are two live copies of the home screen in one process, and only one is on screen at a time. They stay in step by re-applying on show, with no general change signal between them. Whichever copy is shown next reads the Settings again and redraws the look, and rebuilds its Dock when the Dock's revisions (#1) differ from the ones it last built with. We rejected a process-wide signal because, once the Dock has its revisions, nothing else needs to reach a hidden copy. A signal would add a subscription seam with one real use.

The one exception is the Night mode veil over other apps, which must change while no home screen is in front. It is not driven by either copy: the accessibility service asks Night for the state itself (#6).

## Consequences

A new Setting or state whose effect must be seen while both home screens are hidden must be driven from outside them, as the veil is. It must not reach from one copy into the other.
