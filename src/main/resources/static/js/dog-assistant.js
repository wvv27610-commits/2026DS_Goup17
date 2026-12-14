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
  { zh: '狗狗可以吃哪些水果？', en: 'Which fruits are safe for dogs to eat?' },
  { zh: '狗狗為什麼會舔人的手？', en: 'Why do dogs lick people’s hands?' },
  { zh: '怎麼教狗狗坐下和等待？', en: 'How can I teach my dog to sit and stay?' },
  { zh: '狗狗一直吠叫可能有哪些原因？', en: 'What might cause a dog to bark frequently?' },
  { zh: '如何幫助狗狗適應獨自在家？', en: 'How can I help my dog feel comfortable home alone?' },
  { zh: '狗狗為什麼會追自己的尾巴？', en: 'Why do dogs chase their tails?' },
  { zh: '幼犬幾個月可以開始訓練？', en: 'When can puppies start training?' },
  { zh: '狗狗每天散步幾次比較合適？', en: 'How many walks does a dog need each day?' },
  { zh: '下雨天可以怎麼讓狗狗消耗精力？', en: 'How can I keep my dog active on a rainy day?' },
  { zh: '如何挑選適合狗狗的胸背帶？', en: 'How do I choose a suitable harness for my dog?' },
  { zh: '狗狗怕打雷時可以怎麼安撫？', en: 'How can I comfort my dog during thunderstorms?' },
  { zh: '為什麼狗狗喜歡睡在主人旁邊？', en: 'Why do dogs like sleeping beside their owners?' },
  { zh: '狗狗可以吃哪些蔬菜？', en: 'Which vegetables are safe for dogs to eat?' },
  { zh: '狗狗不能吃哪些常見食物？', en: 'Which common foods should dogs avoid?' },
  { zh: '如何幫狗狗刷牙？', en: 'How can I brush my dog’s teeth?' },
  { zh: '狗狗多久需要洗一次澡？', en: 'How often should a dog be bathed?' },
  { zh: '怎麼替狗狗梳理毛髮？', en: 'How should I brush my dog’s coat?' },
  { zh: '狗狗掉毛時如何整理居家環境？', en: 'How can I manage dog hair around the home?' },
  { zh: '狗狗的耳朵需要怎麼清潔？', en: 'How should I clean my dog’s ears?' },
  { zh: '狗狗一直抓癢應該留意什麼？', en: 'What should I watch for if my dog keeps scratching?' },
  { zh: '如何讓新領養的狗狗適應新家？', en: 'How can I help an adopted dog settle into a new home?' },
  { zh: '家裡有小孩時如何讓孩子安全地和狗狗相處？', en: 'How can children interact safely with dogs?' },
  { zh: '如何讓狗狗習慣搭車？', en: 'How can I help my dog get used to car rides?' },
  { zh: '狗狗為什麼會把玩具叼給主人？', en: 'Why do dogs bring their toys to their owners?' },
  { zh: '狗狗能分辨顏色嗎？', en: 'Can dogs see colors?' },
  { zh: '狗狗的鬍鬚有什麼作用？', en: 'What are a dog’s whiskers for?' },
  { zh: '為什麼狗狗睡覺時會抽動？', en: 'Why do dogs twitch while sleeping?' },
  { zh: '狗狗放屁很頻繁可能跟什麼有關？', en: 'What might cause a dog to pass gas frequently?' },
  { zh: '如何挑選適合狗狗的玩具？', en: 'How do I choose suitable toys for my dog?' },
  { zh: '狗狗通常不喜歡被摸哪些地方？', en: 'Where do dogs generally prefer not to be petted?' },
  { zh: '如何判斷狗狗是否感到緊張？', en: 'How can I tell if my dog is feeling stressed?' },
  { zh: '狗狗的社會化訓練應該怎麼開始？', en: 'How should I start socializing my dog?' },
  { zh: '如何訓練狗狗在固定地方上廁所？', en: 'How can I housetrain my dog to use a designated spot?' },
  { zh: '狗狗護食時可以如何安全處理？', en: 'How can I safely manage food guarding in dogs?' },
  { zh: '狗狗有口臭可以怎麼處理？', en: 'What can I do about my dog’s bad breath?' },
  { zh: '狗狗打疫苗前後有哪些注意事項？', en: 'What should I know before and after my dog’s vaccinations?' },
  { zh: '年長的狗狗日常照護要注意什麼？', en: 'What should I consider when caring for a senior dog?' },
  { zh: '夏天帶狗狗外出要注意什麼？', en: 'What should I keep in mind when taking my dog out in summer?' },
  { zh: '冬天如何幫短毛狗狗保暖？', en: 'How can I keep a short-haired dog warm in winter?' },
  { zh: '狗狗喝水量突然改變需要注意嗎？', en: 'Should I be concerned if my dog’s water intake suddenly changes?' },
  { zh: '怎麼幫狗狗準備嗅聞遊戲？', en: 'How can I set up scent games for my dog?' },
  { zh: '狗狗初次見面時如何安全地互相介紹？', en: 'How can I safely introduce dogs to each other?' },
  { zh: '如何為狗狗選擇合適的項圈？', en: 'How do I choose a suitable collar for my dog?' },
  { zh: '狗狗為什麼會用爪子扒主人？', en: 'Why do dogs paw at their owners?' },
  { zh: '狗狗在家亂咬東西可以怎麼改善？', en: 'How can I stop my dog from chewing things at home?' }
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
