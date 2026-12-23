# Ajustes que quebraram outros

[Índice](INDEX.md) · [Testes](TESTES.md) · [Restrições](RESTRICOES.md)

Leia antes de mudar a leitura, o preenchimento dos balões ou o desenho da tradução. Registre aqui todo caso novo,
no mesmo PR que o corrige.

## Casos

| Mudança | O que quebrou | Correção | O que protege hoje |
| --- | --- | --- | --- |
| v0.0.69: o texto passou a seguir a forma do balão | Textos em balões colados ficaram por cima uns dos outros | v0.0.70 (#73): cada linha usa só o espaço mais perto do próprio bloco | Só a conferência manual |
| Atualização vinda do Mihon | Extensões feitas para a biblioteca 1.4 pararam de carregar | v0.0.93 (#97) | Só a conferência manual |
| v0.0.94 (#102): busca de atualização pelas páginas do GitHub quando a API recusa | A tela de atualização ficava sem as notas da versão | v0.0.101 (#112) | `ReleaseNotesPageTest` |
| v0.0.95 (#103): tirar frases japonesas da lista de nomes aprendidos | O glossário japonês era apagado a cada abertura: cada capítulo traduzia os termos do seu jeito e buscava a série de novo | v0.0.106: só a lista de nomes em inglês deixa os termos japoneses de fora | Só a conferência manual |
| v0.0.100 (#109): pintura limitada ao contorno arredondado do balão | Sobravam pedaços de letras japonesas nos cantos | v0.0.102 (#114): a caixa das letras originais também é pintada | Só a conferência manual |
| v0.0.104 (#117): perguntar de novo sobre os balões que o modelo marca como ruído | Rabiscos e rostos lidos como texto ganhavam uma frase inventada | #118: só pergunta de novo sobre o que parece fala dentro de balões | `MissingBlocksTest`, `BubbleReaderTest`, `repetir.sh` |
| v0.0.105 (#118): não perguntar de novo sobre o que o modelo marca como ruído fora de balão | Um rótulo desenhado na cena (JJK 271, página 5) e textos da revista nas páginas 1 a 3 deixaram de ser traduzidos | #120: pergunta de novo quando há 10 letras ou mais e algum kanji, o que nenhum rabisco teve | `MissingBlocksTest`, `repetir.sh` |
| #118, antes de lançar: não perguntar de novo sobre textos com menos de 10 letras | Falas curtas de verdade, como “WHAT?!”, perdiam a segunda tentativa | #118: vale a forma das letras, não só a quantidade | `MissingBlocksTest`, `repetir.sh` |
| #118, antes de lançar: não pintar o rosto ao lado do balão com o MangaLens | Num manhwa, o personagem que o modelo tinha deixado de fora passou a ser pintado | #118: o que o modelo deixou de fora sai primeiro | `BubbleMaskTest`, `repetir.sh` |

O desenho na tela (`TranslationRenderer`) quase não tem testes automáticos. Por isso os casos de posição e pintura
dependem de olhar as páginas.

## Antes de lançar uma versão

1. Rode `./gradlew check`.
2. Rode [`repetir.sh`](TESTES.md#repetir-todos-os-capítulos-salvos) na pasta de capítulos salvos. Ela deve ter o
   capítulo que motivou cada caso da tabela na leitura ou na pintura. O que o comando não cobre precisa ser repetido à
   parte.
3. Olhe cada bloco que mudou na página. Um bloco que mudou sem motivo é uma regressão. Aceite o resultado novo só depois.
4. Siga o efeito pelas etapas seguintes: glossário, revisão, cada tradutor, pintura e desenho. O caso da v0.0.104
   apareceu numa etapa diferente da que foi alterada.
5. Escreva no PR quais capítulos foram conferidos e o que não foi testado no celular.

As páginas dos capítulos têm direitos autorais e não entram no repositório.

## Ao corrigir uma regressão

Escreva um teste que falhe no código anterior sempre que a regra puder ser testada sem Android. Se não puder,
anote “Só a conferência manual” na tabela.
