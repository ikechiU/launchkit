/** "Dec 24, 2026", in the reader's own time zone. */
export const date = (iso: string) => new Date(iso).toLocaleDateString('en-CA', { year: 'numeric', month: 'short', day: 'numeric' })

/** "Dec 24, 2026, 3:05 p.m." */
export const dateTime = (iso: string) => new Date(iso).toLocaleString('en-CA', { dateStyle: 'medium', timeStyle: 'short' })
