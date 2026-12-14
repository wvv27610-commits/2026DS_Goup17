const facts = [
  {
    zh: '散步時讓狗狗嗅聞周遭氣味，是很好的探索與腦力活動。',
    en: 'Sniffing on walks is a great way for dogs to explore and exercise their minds.'
  },
  {
    zh: '狗狗搖尾巴是在傳遞訊息，不一定代表開心；也要觀察牠的姿勢和表情。',
    en: 'Tail wagging is communication, not always a sign of happiness. Notice the whole body.'
  },
  {
    zh: '狗狗打哈欠有時不只是想睡，也可能是在表達緊張；要看當下情境。',
    en: 'A yawn can mean more than sleepiness; dogs may also yawn when stressed. Context matters.'
  },
  {
    zh: '短時間、正向的訓練，並及時獎勵想要的行為，通常更容易讓狗狗理解。',
    en: 'Short, positive training sessions with timely rewards can help dogs learn.'
  },
  {
    zh: '每隻狗狗適合的運動量不同，散步安排要考慮年齡、健康和體型。',
    en: 'A dog’s exercise needs vary. Consider age, health, and build when planning walks.'
  },
  {
    zh: '狗狗主要透過嗅覺探索世界；散步時適度停下來聞聞也很重要。',
    en: 'Dogs explore the world largely through smell, so pauses to sniff matter on walks.'
  },
  {
    zh: '狗狗需要隨時有乾淨飲水，尤其在運動或天氣炎熱之後。',
    en: 'Dogs should always have access to clean water, especially after exercise or in hot weather.'
  }
];

const topics = [
  { zh: '狗狗為什麼會歪頭？', en: 'Why do dogs tilt their heads?' },
  { zh: '狗狗散步時為什麼一直聞地面？', en: 'Why do dogs sniff so much on walks?' },
  { zh: '狗狗一天需要睡多久？', en: 'How much sleep do dogs need each day?' },
  { zh: '狗狗搖尾巴一定代表開心嗎？', en: 'Does a wagging tail always mean a dog is happy?' },
  { zh: '如何讓狗狗適應剪指甲？', en: 'How can I help my dog get used to nail trimming?' },
  { zh: '狗狗可以吃哪些水果？', en: 'Which fruits are safe for dogs to eat?' }
];

export function initDogAssistant({ input, form, getLanguage }) {
  const toggle = document.getElementById('dog-assistant-toggle');
  const panel = document.getElementById('dog-assistant-panel');
  const fact = document.getElementById('dog-assistant-fact');
  const topicButton = document.getElementById('dog-assistant-topic');
  const wrapper = toggle.closest('.dog-assistant');

  function isEnglish() {
    return getLanguage()?.toLowerCase().startsWith('en');
  }

  function render() {
    const now = new Date();
    const day = Math.floor(Date.UTC(now.getFullYear(), now.getMonth(), now.getDate()) / 86400000);
    fact.textContent = facts[day % facts.length][isEnglish() ? 'en' : 'zh'];
  }

  function closePanel() {
    panel.hidden = true;
    toggle.setAttribute('aria-expanded', 'false');
  }

  toggle.addEventListener('click', () => {
    const isOpen = !panel.hidden;
    panel.hidden = isOpen;
    toggle.setAttribute('aria-expanded', String(!isOpen));
  });

  topicButton.addEventListener('click', () => {
    const language = isEnglish() ? 'en' : 'zh';
    const topic = topics[Math.floor(Math.random() * topics.length)][language];
    input.value = topic;
    closePanel();
    form.requestSubmit();
  });

  document.addEventListener('click', event => {
    if (!panel.hidden && !wrapper.contains(event.target)) closePanel();
  });

  document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && !panel.hidden) {
      closePanel();
      toggle.focus();
    }
  });

  render();
  return render;
}
