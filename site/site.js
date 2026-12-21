const scene = document.querySelector('#scene')
const slider = scene.querySelector('input')
const language = document.querySelector('#lang')
const labels = [...document.querySelectorAll('[data-en]')]
const modes = [...document.querySelectorAll('[data-mode]')]
const guide = document.querySelector('#manual')
const portugueseGuide = guide.href
let english = false
let mode = 'local'

for (const label of labels) label.dataset.pt = label.textContent

function split(value) {
  slider.value = value
  scene.style.setProperty('--split', slider.value + '%')
  scene.querySelector('.handle').hidden = +value === 0 || +value === 100
  slider.setAttribute('aria-valuetext', value + '% ' + (english ? 'original' : 'em inglês'))
}
slider.oninput = () => split(slider.value)
for (const button of document.querySelectorAll('[data-split]')) {
  button.onclick = () => split(button.dataset.split)
}

const guides = {
  local: [
    ['Toque em “Mangá em inglês, offline” ou “Raw em japonês, offline”. Se o atalho não aparecer, selecione “Neste aparelho (offline)”.',
     'Tap “English manga, offline” or “Japanese raws, offline”. If the shortcut is missing, select “On this device (offline)”.'],
    ['Use ML Kit e o detector no aparelho. Desligue a revisão e conecte-se ao Wi-Fi para baixar o idioma.',
     'Use ML Kit and the on-device detector. Turn off review and connect to Wi-Fi for the first language download.']
  ],
  gemini: [
    ['Toque em “Mangá em inglês, Gemini” ou “Raw em japonês, Gemini”, ou selecione Gemini como tradutor. Confira os preços e crie uma chave no ',
     'Tap “English manga, Gemini” or “Japanese raws, Gemini”, or choose Gemini as your translator. Check pricing and create a key in ',
     'Google AI Studio', 'https://aistudio.google.com/apikey'],
    ['Cole a chave em “Chave da API” no app. Escolha um modelo que aceite imagens. O Gemini recebe as páginas.',
     'Paste the key into “API key” in the app. Choose a model that accepts images. Gemini receives the pages.']
  ],
  text: [
    ['Escolha DeepL, Groq, OpenRouter ou Cerebras como tradutor. Crie uma chave de API no site do serviço.',
     'Choose DeepL, Groq, OpenRouter or Cerebras as your translator. Create an API key on the provider’s site.'],
    ['Cole a chave no app. Selecione um modelo de chat se solicitado. Mantenha a revisão desligada no primeiro teste.',
     'Paste the key in the app. Choose a chat model if asked. Leave review off for the first test.']
  ]
}
const lastStep = ['Confira o idioma de destino. Abra um capítulo em inglês ou japonês de uma fonte online e toque no ícone de tradução do leitor.',
  'Check the target language. Open an English or Japanese chapter from an online source and tap the translation icon in the reader.']

function renderGuide() {
  for (const button of modes) button.setAttribute('aria-pressed', String(button.dataset.mode === mode))
  const steps = [...guides[mode], lastStep].map(([pt, en, title, href]) => {
    const item = document.createElement('li')
    item.textContent = english ? en : pt
    if (href) {
      const link = document.createElement('a')
      link.href = href
      link.textContent = title
      item.append(link, '.')
    }
    return item
  })
  document.querySelector('#steps').replaceChildren(...steps)
}
for (const button of modes) {
  button.onclick = () => {
    mode = button.dataset.mode
    renderGuide()
  }
}
language.onclick = () => {
  english = !english
  document.documentElement.lang = english ? 'en' : 'pt-BR'
  document.title = english ? 'MihonWT · Manga translation on Android' : 'MihonWT · Tradução de mangás no Android'
  language.lang = english ? 'pt-BR' : 'en'
  language.textContent = english ? 'Português' : 'English'
  for (const label of labels) label.textContent = english ? label.dataset.en : label.dataset.pt
  guide.href = english ? 'https://github.com/LirouVictor/mihonwt/blob/main/README.en.md' : portugueseGuide
  scene.setAttribute('aria-label', english ? 'English on the left, Portuguese on the right' : 'Inglês à esquerda e português à direita')
  slider.setAttribute('aria-label', english ? 'Proportion of the original page' : 'Parte da página em inglês')
  split(slider.value)
  renderGuide()
}
split(slider.value)
renderGuide()
