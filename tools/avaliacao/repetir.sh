#!/usr/bin/env bash
# Repete a leitura e a pintura dos capítulos salvos e mostra os balões que mudaram desde o último resultado aceito.
# Uso: repetir.sh [--aceitar] PASTA_DOS_CAPITULOS [CAPITULO...]
set -euo pipefail
cd "$(dirname "$0")/../.."

aceitar=
if [[ "${1:-}" == --aceitar ]]; then
    aceitar=1
    shift
fi
if [[ $# -eq 0 ]]; then
    sed -n '2,3s/^# //p' "$0" >&2
    exit 2
fi
pasta=$(cd "$1" && pwd)
shift
capitulos=()
if [[ $# -gt 0 ]]; then
    for nome in "$@"; do capitulos+=("$pasta/$nome"); done
else
    for paginas in "$pasta"/*/paginas; do capitulos+=("$(dirname "$paginas")"); done
fi

ferramenta=tools/avaliacao/repetir
testes=app/src/test/java
saida=$PWD/build/avaliacao/repetir
modelos=${MIHONWT_MODELOS:-$PWD/build/avaliacao/modelos}
rm -rf "$saida"
mkdir -p "$saida"

if [[ -z "${PYTHON:-}" ]]; then
    venv=build/avaliacao/venv
    [[ -x "$venv/bin/python" ]] || python3 -m venv "$venv"
    PYTHON=$venv/bin/python
    "$PYTHON" -m pip install --quiet --disable-pip-version-check -r tools/avaliacao/requirements.txt
fi
"$PYTHON" "$ferramenta/modelos.py" baixar "$modelos"

copiados=("$testes/RepeatChaptersTest.kt" "$testes/android" "$testes/ai")
for caminho in "${copiados[@]}"; do
    if [[ -e "$caminho" ]]; then
        echo "$caminho já existe. Remova antes de repetir." >&2
        exit 2
    fi
done
servidor=
limpar() {
    if [[ -n "$servidor" ]]; then kill "$servidor" 2>/dev/null || true; fi
    rm -rf "${copiados[@]}"
}
trap limpar EXIT
cp -r "$ferramenta/RepeatChaptersTest.kt" "$ferramenta/android" "$ferramenta/ai" "$testes/"

"$PYTHON" "$ferramenta/modelos.py" servir "$saida/porta" &
servidor=$!
until [[ -s "$saida/porta" ]]; do
    kill -0 "$servidor"
    sleep 0.2
done

REPETIR_PORTA=$(cat "$saida/porta") REPETIR_MODELOS=$modelos REPETIR_SAIDA=$saida \
    REPETIR_CAPITULOS=$(IFS=:; echo "${capitulos[*]}") \
    ./gradlew ${GRADLE_OPCOES:-} --quiet :app:testDebugUnitTest --rerun --tests '*RepeatChaptersTest*'

if [[ -n "$aceitar" ]]; then
    for capitulo in "${capitulos[@]}"; do cp "$saida/$(basename "$capitulo").json" "$capitulo/aceito.json"; done
    echo "Resultado aceito em ${#capitulos[@]} capítulos."
    exit
fi
"$PYTHON" "$ferramenta/comparar.py" "$saida" "${capitulos[@]}"
