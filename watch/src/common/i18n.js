import storage from '@system.storage'
import configuration from '@system.configuration'

const LANG_KEY = 'ds_lang'
let cachedLang = ''

const STRINGS = {
  ru: {
    appName: 'DeepSeek',
    chatsTitle: 'Чаты (10)',
    newChat: 'Новый',
    offline: 'Компаньон не в сети',
    hookNeeded: 'Включите LSPosed',
    online: 'В сети',
    emptyChats: 'Нет чатов. Нажмите + или откройте DeepSeek на телефоне.',
    emptyMsgs: 'Напишите сообщение, чтобы начать диалог.',
    chatLoading: 'Чат загружается...',
    thinking: 'DeepSeek думает...',
    writeMsg: 'Написать...',
    you: 'Вы',
    ai: 'DeepSeek',
    send: 'Отпр',
    cancel: 'Отмена',
    placeholder: 'Введите текст...',
    enterText: 'Введите сообщение',
    sent: 'Отправлено',
    space: 'Пробел',
    langBtn: 'RU',
    untitled: 'Без названия',
    loading: 'Загрузка...',
    deepThink: 'Раздумье',
    webSearch: 'Поиск',
    searchedSites: 'Просмотрено сайтов: ',
    attachedFile: 'Файл',
    attachedFiles: 'Файлы: ',
    madeBy: 'Сделано visEXE',
    qrHint: 'Ссылка на скачивание компаньона и приложения для часов',
    back: 'Назад'
  },
  en: {
    appName: 'DeepSeek',
    chatsTitle: 'Chats (10)',
    newChat: 'New',
    offline: 'Companion offline',
    hookNeeded: 'Enable LSPosed',
    online: 'Online',
    emptyChats: 'No chats yet. Tap + or open DeepSeek on phone.',
    emptyMsgs: 'Send a message to start chatting.',
    chatLoading: 'Chat loading...',
    thinking: 'DeepSeek is thinking...',
    writeMsg: 'Message...',
    you: 'You',
    ai: 'DeepSeek',
    send: 'Send',
    cancel: 'Cancel',
    placeholder: 'Type message...',
    enterText: 'Enter a message',
    sent: 'Sent',
    space: 'Space',
    langBtn: 'EN',
    untitled: 'Untitled',
    loading: 'Loading...',
    deepThink: 'DeepThink',
    webSearch: 'Search',
    searchedSites: 'Searched sites: ',
    attachedFile: 'File',
    attachedFiles: 'Files: ',
    madeBy: 'Created by visEXE',
    qrHint: 'Download link for companion and watch app',
    back: 'Back'
  }
}

export function detectDefaultLang() {
  return 'en'
}

export function setCachedLang(lang) {
  if (lang === 'en' || lang === 'ru') {
    cachedLang = lang
  }
}

export function getCachedLang() {
  return cachedLang || detectDefaultLang()
}

export function loadLang(cb) {
  if (cachedLang) {
    cb(cachedLang, true)
  }
  storage.get({
    key: LANG_KEY,
    default: '',
    success: (val) => {
      const raw = (val && typeof val === 'object' && typeof val.data === 'string') ? val.data : val
      if (raw === 'ru' || raw === 'en') {
        cachedLang = raw
        cb(raw, true)
      } else {
        cachedLang = detectDefaultLang()
        cb(cachedLang, false)
      }
    },
    fail: () => {
      cachedLang = detectDefaultLang()
      cb(cachedLang, false)
    }
  })
}

export function saveLang(lang) {
  cachedLang = lang === 'en' ? 'en' : 'ru'
  storage.set({
    key: LANG_KEY,
    value: cachedLang,
    fail: (data, code) => {
      console.error('saveLang fail', code)
    }
  })
}

export function t(lang, key) {
  const dict = STRINGS[lang === 'en' ? 'en' : 'ru']
  return dict[key] || key
}
