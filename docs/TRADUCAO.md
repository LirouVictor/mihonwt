# Primeira tradução no MihonWT

Use um capítulo curto **em inglês** ou um **raw em japonês** de uma fonte online. Pode ser um capítulo que você baixou pelo app.
Arquivos importados como fonte local ainda não são compatíveis. Para instalar, baixe o APK na
[página de versões](https://github.com/LirouVictor/mihonwt/releases/latest).

## Configuração rápida

Em **Configurações › Tradução › Configuração rápida**, toque em uma das quatro opções:

| Opção | Quem lê o texto | Tradutor |
| --- | --- | --- |
| **Mangá em inglês, offline** | ML Kit | Neste aparelho (offline) |
| **Mangá em inglês, Gemini** | ML Kit | Gemini |
| **Raw em japonês, offline** | charspot (japonês) | Neste aparelho (offline) |
| **Raw em japonês, Gemini** | charspot (japonês) | Gemini |

Depois de confirmar, o atalho troca serviço, leitor e detector, e põe como **Idioma da tradução** o idioma do app. O
atalho em uso fica marcado. Para
traduzir para outro idioma, troque-o logo abaixo. Todas as opções usam o detector local e desligam a tradução ao
baixar e a antecipada; as de inglês também desligam a revisão. A chave e o modelo de cada serviço continuam salvos.
O atalho não inicia uma tradução. Com Gemini, complete o cadastro abaixo. No modo local, vá ao passo 5.

As opções de japonês baixam no primeiro uso o leitor charspot, um segundo detector para legendas e um leitor de
números (PP-OCRv6 mangá), cerca de 78 MB no total. O modelo do charspot é livre só para uso não comercial. Num capítulo de teste, um modelo maior
do Gemini (flash em vez de flash-lite) traduziu o japonês bem melhor.

Com **Japonês** em **Idioma do mangá**, a opção **Hayai (japonês, mais preciso)** troca o charspot pelo Hayai OCR: nos capítulos de
teste ele errou metade das letras e manteve os números inteiros, mas é várias vezes mais lento e baixa cerca de
185 MB no primeiro uso. O menu do capítulo mostra quanto tempo a leitura levou.

Para versões sem os atalhos, siga a configuração manual.

## Preenchimento dos balões

Em **Preenchimento dos balões**, escolha o que encontra o interior de cada balão para cobrir o texto original:

| Opção | Baixa no primeiro uso | Como se saiu nas páginas de teste |
| --- | --- | --- |
| **O próprio app** (padrão) | Nada | Bom em balões brancos, irregular nos transparentes |
| **MangaLens** | 12 MB | O mais regular nos transparentes e o mais rápido dos três modelos. Só para uso não comercial |
| **kitsumed** | 109 MB | Limpo quando acha o balão, mas perde alguns transparentes |
| **MobileSAM** | 45 MB | Bom em balões brancos, irregular em alguns transparentes |

A troca vale para os capítulos traduzidos depois dela. O menu do capítulo mostra quanto tempo o modelo levou. Para
apagar um deles, escolha outra opção e toque no modelo em **Modelos baixados**.

## Quero testar sem criar conta

1. Conecte o celular ao Wi-Fi e abra **Configurações › Tradução**.
2. Em **Básico**, escolha o **Idioma do mangá**, o **Idioma da tradução** e, em **Serviço de tradução**,
   **Neste aparelho (offline)**.
3. Em **Qualidade da leitura**, use **ML Kit** (ou **charspot**, para japonês) em **Quem lê o texto** e **Detector no
   aparelho** em **Quem encontra os balões**. O primeiro lê as letras e o segundo separa as falas. Deixe
   **Corrigir o texto antes de traduzir** desligado.
4. Para testar só um capítulo, desative **Traduzir ao baixar** e **Traduzir o próximo capítulo durante a leitura**.
5. Toque no ícone de tradução ao lado do capítulo ou na barra inferior do leitor. Aguarde o download inicial
   dos modelos de idioma. Quando aparecer **Pronto para ler**, abra o capítulo e confira os primeiros balões.

O tradutor local funciona sem conexão depois que os modelos e as páginas estão no aparelho. Com rede disponível,
o app ainda pode consultar o título da obra no AniList, no Jikan e, se já houver uma chave configurada,
no Gemini para iniciar o glossário. Se precisar evitar qualquer tráfego, desconecte o aparelho após os downloads.

## Quero usar o Gemini

O Gemini recebe texto e imagens das páginas. Confira os termos, a disponibilidade do modelo, os limites e o preço
na sua conta. Uma assinatura de chat por si só não garante acesso à API.

1. Em **Configurações › Tradução › Serviço de tradução**, selecione **Gemini**. Mantenha **ML Kit**
   e **Detector no aparelho** no primeiro teste. O Gemini já usa as imagens ao traduzir.
2. Se ainda não houver chave, toque em **Obter uma chave no site Google AI Studio** ou abra
   [Google AI Studio](https://aistudio.google.com/apikey) no navegador.
3. Entre com sua conta Google ou crie uma. Leia os termos. Se precisar de uma chave nova, escolha
   **Create API key** e selecione ou crie um projeto quando solicitado.
4. Copie a chave, volte ao MihonWT, toque em **Chave da API**, cole e confirme. A chave é um código
   secreto que permite usar a sua cota. Nunca cole a senha da conta nesse campo.
5. Confira **Modelo**. Se o modelo sugerido estiver indisponível, escolha um que aceite imagens na sua conta.
6. Teste como no passo 5 da seção anterior. Para comparar com a tradução local, use **Traduzir de novo**.
   **Isso apaga a tradução anterior antes de iniciar a nova**, mesmo se a nova tentativa falhar.

A chave fica criptografada no aparelho, separada por serviço e fora do backup. Ao reinstalar, informe-a
novamente. Se uma chave aparecer em uma captura de tela ou mensagem pública, revogue-a no provedor e gere outra.

## Quero outro serviço

Escolha o serviço e abra o atalho da chave ou um dos links abaixo. Entre na conta, confira o plano e crie
uma chave de API. Cole a chave no MihonWT, confirme e escolha um modelo quando o campo aparecer.

| Serviço | Detalhe importante |
| --- | --- |
| [DeepL API](https://www.deepl.com/pro-api) | Escolha um plano de API. Copie a chave inteira, inclusive o final `:fx` se houver. Não precisa escolher modelo. |
| [Groq](https://console.groq.com/keys), [OpenRouter](https://openrouter.ai/settings/keys) ou [Cerebras](https://cloud.cerebras.ai/) | Selecione um modelo de chat disponível para sua chave. O app envia texto para tradução. |
| Outro endereço compatível com OpenAI | Informe o endereço base da API, a chave desse servidor e o modelo. Use apenas um servidor confiável. |

## Qual combinação experimentar?

| O que você percebe | Quem lê o texto | Quem encontra os balões | Tradução e revisão |
| --- | --- | --- | --- |
| Quero começar sem chave | ML Kit | Detector no aparelho | Neste aparelho, sem revisão |
| Quero contexto visual | ML Kit | Detector no aparelho | Gemini |
| Letras pequenas ou trocadas | PP-OCRv6 | Detector no aparelho | Mantenha o tradutor para comparar |
| Letras estilizadas de mangá | ML Kit + Baberu | Detector no aparelho | Mantenha o tradutor. A primeira leitura baixa cerca de 158 MB |
| Raw em japonês | charspot (japonês) | Detector no aparelho | Qualquer tradutor. A primeira leitura baixa cerca de 78 MB |
| Raw em japonês com menos erros, sem pressa | Hayai (japonês) | Detector no aparelho | Qualquer tradutor. A primeira leitura baixa cerca de 185 MB |
| Faltam legendas ou duas falas se misturam | ML Kit | Gemini, pela imagem | Gemini. Confira a posição do texto |
| Quero incluir onomatopeias | ML Kit | Só o OCR | Qualquer tradutor. Pode incluir placas e ruído |
| Quero revisar sem enviar imagens | PP-OCRv6 | Detector no aparelho | DeepL com revisão pelo Groq ou Gemini sem imagens |

**Baberu só relê balões do detector local.** Com “Só o OCR” ou com o Gemini encontrando os balões,
fica a leitura do ML Kit. Se mudar o tradutor e deixar “Gemini, pela imagem”, o detector local assume.

A revisão é opcional e pode consumir cota adicional. Com outro tradutor selecionado, ligue **Corrigir o texto
antes de traduzir**, escolha **Serviço da revisão** e confira a chave e o modelo dessa seção. Groq revisa
texto. No Gemini, **Enviar as páginas ao Gemini** controla as imagens da revisão. Isso também vale se o
tradutor for offline. Em **Aparência › Fonte**, você pode ajustar a letra dos balões. Para manter o desenho original, experimente **Traduzir só o balão tocado**.

## Se algo der errado

| Sintoma | O que verificar |
| --- | --- |
| Chave ausente ou recusada | Confira o serviço e cole novamente a chave completa, sem espaços. Verifique se ela está ativa no projeto correto. |
| A lista de modelos não abre | Confira a internet, a chave e o endereço da API. Se souber o identificador exato do modelo, digite-o em **Modelo**. |
| Cota esgotada | Desative a tradução antecipada e ao baixar. Consulte o painel do provedor ou use a opção local com revisão desligada. |
| Revisão não apareceu | Confira chave e modelo do revisor e o relatório do capítulo. Um lote pode seguir sem revisão. |
| Ficou no idioma antigo | A troca vale para as próximas traduções. Use **Traduzir de novo** apenas se puder substituir a anterior. |
| Demorou muito | No menu do capítulo, compare o tempo de OCR, detecção, revisão e tradução. Se a demora for na tradução, trocar o OCR dificilmente resolverá. |

[Voltar ao README](../README.pt-BR.md) · [Como o app processa cada página](ARQUITETURA.md)
