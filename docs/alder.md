# Opening titles in Alder

Glassio can open movie and series pages in [Alder](https://github.com/aradhyas8/Alder) while selecting the matching Alder profile. This integration uses Alder's exported Android activity; it does not require ADB, a Glassio sign-in to Alder, or a change to Alder.

## Set up

1. Install Alder. Its dock shortcut works without any Glassio profile mapping and follows Alder's usual entry flow: a picker when needed, or the sole profile.
2. To select an Alder profile automatically, switch to a Glassio profile and open **Settings → Accounts & profiles → Alder profile ID**. Enter the numeric ID of the corresponding Alder profile. Repeat for each Glassio profile that needs a mapping.
3. To open titles in Alder, set **Open titles in** to **Alder**. Title launching requires a mapping. This is an explicit choice; **Auto** retains its existing Nuvio and Stremio priority.

Alder assigns numeric profile IDs when profiles are created. Glassio cannot inspect Alder's private profile list, so confirm the mapping before relying on it. If a configured ID no longer exists, Glassio requests Alder's profile picker, including when Alder has only one profile. An ID that belongs to a different existing Alder profile cannot be detected by Glassio. Alder still enforces its own PIN and sign-in checks. Glassio shows a message when Alder is missing or a required mapping is blank or invalid.

The Alder ID is stored with the active Glassio profile's settings and is not copied to newly created profiles. Glassio's existing configuration backup includes it in each profile's settings. TV-to-TV configuration sync leaves each TV's Alder mapping local, even when the main TV has a different mapping or none. The mapping contains no Alder password or authentication key.

## What opens

Catalogue, search, Library, and ordinary Continue Watching title actions use Glassio's selected title target. A dock shortcut for Alder opens its home screen under the mapped profile. **Open where it was watched** can still send Continue Watching titles to their source app; a Stremio-sourced title uses Alder when Alder is selected. Glassio's other source and platform app preferences keep their existing priority. Choosing another target restores its existing behavior.

For title launches, Glassio opens `dev.alder.ProfilesActivity` with these string extras:

| Extra | Value |
| --- | --- |
| `signIn` | Alder profile ID, for example `"1"` |
| `type` | `"movie"` or `"series"` |
| `id` | The title ID, such as an IMDb ID |

With a mapping, Glassio also sends the Boolean `pick=true`. Alder 1.4 uses it to show the profile picker if `signIn` does not match a saved profile; a matching `signIn` still enters that profile. The dock shortcut sends `signIn` and `pick` when mapped, or no extras when unmapped. Alder's normal PIN and sign-in checks remain in place, and it opens `DetailsActivity` when the title ID is valid.

## Compatibility limits

The intent contract was checked against Alder 1.4. A later Alder release could change its package, exported activity, or accepted extras. Glassio passes a series title ID but no episode ID: Alder 1.4's external entry point does not offer an episode override. Alder chooses its Play/Resume episode from the selected Alder profile's own library progress, which may differ from the episode shown by Glassio's Continue Watching row. Glassio opens a title page; it does not start playback or choose streams automatically.
