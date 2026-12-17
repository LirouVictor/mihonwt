#!/usr/bin/env bash
set -eo pipefail
cd "$(dirname "$0")/../.."

if [[ -f /workspace/.mihonwt-tools/env.sh ]]; then
    source /workspace/.mihonwt-tools/env.sh
fi
set -u
: "${ANDROID_HOME:=${ANDROID_SDK_ROOT:-}}"
if [[ ! -d "$ANDROID_HOME/platforms" ]]; then
    echo 'Configure ANDROID_HOME com o SDK Android do projeto e use JDK 21.' >&2
    exit 1
fi
export ANDROID_HOME
echo "Base local: $(git rev-parse HEAD)"
if main=$(git ls-remote --exit-code origin refs/heads/main); then
    remote=${main%%[[:space:]]*}
    if ! git merge-base --is-ancestor "$remote" HEAD 2>/dev/null; then
        echo "Aviso: a main remota ($remote) não está confirmada na base local. Revise a comparação antes de avaliar a versão atual." >&2
    fi
else
    echo 'Aviso: não foi possível conferir a main remota. Os resultados valem apenas para o checkout local.' >&2
fi
git status --short -- app/src/main/java/eu/kanade/translation domain/src/main/java/tachiyomi/domain/translation app/src/main/assets
./gradlew :app:testDebugUnitTest --tests 'eu.kanade.translation.*' --max-workers=1 \
    -Pkotlin.compiler.execution.strategy=in-process

venv=build/avaliacao/venv
if [[ ! -x "$venv/bin/python" ]]; then
    python3 -m venv "$venv"
fi
python="$venv/bin/python"
"$python" -m pip install --disable-pip-version-check -r tools/avaliacao/requirements.txt
"$python" -B -m unittest discover -s tools/avaliacao
report=$(mktemp -d build/avaliacao/amostra.XXXXXXXX)
"$python" tools/avaliacao/capitulo.py .github/assets/before-after.jpg --saida "$report/resultado.csv"
echo "Relatório da amostra em $report/resultado.csv"
