const root = document.documentElement
const theme = document.getElementById('theme')
const menu = document.getElementById('menu')
const nav = document.getElementById('navigation')
function switchTheme(light) {
  root.dataset.theme = light ? 'light' : 'dark'
  theme.setAttribute('aria-pressed', String(light))
}
switchTheme(matchMedia('(prefers-color-scheme: light)').matches)
theme.onclick = () => switchTheme(root.dataset.theme !== 'light')
function showMenu(open) {
  nav.classList.toggle('open', open)
  menu.setAttribute('aria-expanded', String(open))
}
menu.onclick = () => {
  showMenu(!nav.classList.contains('open'))
  if (nav.classList.contains('open')) nav.querySelector('a').focus()
}
nav.onclick = () => showMenu(false)
document.addEventListener('keydown', e => {
  if (e.key === 'Escape' && nav.classList.contains('open')) {
    showMenu(false)
    menu.focus()
  }
})
