// Sets the theme before the first paint, so a dark page never flashes light. A separate file because
// the Content-Security-Policy blocks inline scripts. Keep the rule in step with src/lib/theme.ts.
(function () {
  var saved = null
  try {
    saved = localStorage.getItem('launchkit.theme')
  } catch (e) {
    // Storage is blocked: follow the device.
  }
  var dark = saved === 'dark' || (saved !== 'light' && matchMedia('(prefers-color-scheme: dark)').matches)
  document.documentElement.classList.toggle('dark', dark)
})()
