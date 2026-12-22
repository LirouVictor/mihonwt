const languageButton = document.querySelector('#lang')
const labels = [...document.querySelectorAll('[data-en]')]
const modes = [...document.querySelectorAll('[data-mode]')]
const guide = document.querySelector('#manual')
const portugueseGuide = guide.href
const scene = document.querySelector('.scene')
const slider = scene.querySelector('input')
const originalImage = scene.querySelector('.original')
const translatedImage = scene.querySelector('.translated')
const pairButtons = document.querySelector('.pairs')
const fromButton = document.querySelector('figcaption .from')
const toButton = document.querySelector('figcaption .to')
let english = false
let mode = 'local'

for (const label of labels) label.dataset.pt = label.textContent

const languageNames = {
  en: { pt: 'Inglês', en: 'English', code: 'EN' },
  ja: { pt: 'Japonês', en: 'Japanese', code: 'JA' },
  pt: { pt: 'Português', en: 'Portuguese', code: 'PT-BR' },
  es: { pt: 'Espanhol', en: 'Spanish', code: 'ES' }
}
const pairs = [
  { from: 'en', to: 'pt', original: 'samples/dandadan-en.jpg', translated: 'samples/dandadan-pt.jpg' },
  { from: 'en', to: 'es', original: 'samples/dandadan-en.jpg', translated: 'samples/dandadan-es.jpg' },
  { from: 'ja', to: 'en', original: 'samples/jjk-ja.jpg', translated: 'samples/jjk-en.jpg' },
  { from: 'ja', to: 'pt', original: 'samples/jjk-ja.jpg', translated: 'samples/jjk-pt.jpg' }
]
let pair = pairs[0]
let pairChosen = false

const name = (language) => languageNames[language][english ? 'en' : 'pt']

function split(value) {
  slider.value = value
  scene.style.setProperty('--split', slider.value + '%')
  scene.querySelector('.handle').hidden = +value === 0 || +value === 100
  slider.setAttribute('aria-valuetext', value + '% ' + name(pair.from))
}
slider.oninput = () => split(slider.value)
for (const button of document.querySelectorAll('[data-split]')) {
  button.onclick = () => split(button.dataset.split)
}

function showPair(chosen) {
  pair = chosen
  originalImage.src = pair.original
  translatedImage.src = pair.translated
  fromButton.textContent = 'Original ' + languageNames[pair.from].code
  toButton.textContent = languageNames[pair.to].code
  scene.setAttribute('aria-label', english
    ? `The same page in ${name(pair.from)} on the left and in ${name(pair.to)} on the right`
    : `A mesma página em ${name(pair.from).toLowerCase()} à esquerda e em ${name(pair.to).toLowerCase()} à direita`)
  slider.setAttribute('aria-label', english ? 'Proportion of the original page' : 'Parte da página original')
  const buttons = pairs.map((option) => {
    const button = document.createElement('button')
    button.type = 'button'
    button.setAttribute('aria-pressed', String(option === pair))
    button.textContent = `${name(option.from)} → ${name(option.to)}`
    button.onclick = () => {
      pairChosen = true
      showPair(option)
    }
    return button
  })
  pairButtons.replaceChildren(...buttons)
  pairButtons.setAttribute('aria-label', english ? 'Examples' : 'Exemplos')
  split(slider.value)
}

const guides = {
  local: [
    ['Toque em “Mangá em inglês, offline” ou “Raw em japonês, offline”. Se o atalho não aparecer, selecione “Neste aparelho (offline)”.',
     'Tap “English manga, offline” or “Japanese raws, offline”. If the shortcut is missing, select “On this device (offline)”.'],
    ['Conecte-se ao Wi-Fi no primeiro uso: o app baixa o modelo de idioma e, para japonês, o leitor charspot.',
     'Connect to Wi-Fi the first time: the app downloads the language model and, for Japanese, the charspot reader.']
  ],
  gemini: [
    ['Toque em “Mangá em inglês, Gemini” ou “Raw em japonês, Gemini”. Confira os preços e crie uma chave no ',
     'Tap “English manga, Gemini” or “Japanese raws, Gemini”. Check pricing and create a key in ',
     'Google AI Studio', 'https://aistudio.google.com/apikey'],
    ['Cole a chave em “Chave da API” no app e escolha um modelo que aceite imagens. Para japonês, um modelo flash traduz bem melhor que o flash-lite.',
     'Paste the key into “API key” in the app and choose a model that accepts images. For Japanese, a flash model translates much better than flash-lite.']
  ],
  text: [
    ['Escolha DeepL, Groq, OpenRouter ou Cerebras como tradutor. Crie uma chave de API no site do serviço.',
     'Choose DeepL, Groq, OpenRouter or Cerebras as your translator. Create an API key on the provider’s site.'],
    ['Cole a chave no app. Selecione um modelo de chat se for pedido. Mantenha a revisão desligada no primeiro teste.',
     'Paste the key in the app. Choose a chat model if asked. Leave review off for the first test.']
  ]
}
const lastStep = ['Abra um capítulo em inglês ou japonês de uma fonte online e toque no ícone de tradução do leitor.',
  'Open an English or Japanese chapter from an online source and tap the translation icon in the reader.']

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

function setLanguage(toEnglish) {
  english = toEnglish
  document.documentElement.lang = english ? 'en' : 'pt-BR'
  document.title = english ? 'MihonWT · Manga translated right in the reader' : 'MihonWT · Mangás traduzidos no próprio leitor'
  languageButton.lang = english ? 'pt-BR' : 'en'
  languageButton.textContent = english ? 'Português' : 'English'
  for (const label of labels) label.textContent = english ? label.dataset.en : label.dataset.pt
  guide.href = english ? 'https://github.com/LirouVictor/mihonwt/blob/main/README.en.md#translation' : portugueseGuide
  // An English reader should not land on a sample translated into Portuguese.
  const defaultPair = english ? pairs.find((option) => option.to === 'en') : pairs[0]
  showPair(pairChosen ? pair : defaultPair)
  renderGuide()
}
languageButton.onclick = () => {
  setLanguage(!english)
  localStorage.setItem('language', english ? 'en' : 'pt')
}

const requested = new URLSearchParams(location.search).get('lang') ?? localStorage.getItem('language')
setLanguage(requested ? requested === 'en' : !navigator.language.toLowerCase().startsWith('pt'))
