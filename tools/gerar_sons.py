"""Gera os sons do jogo (sem baixar nada): arquivos WAV em app/src/main/res/raw."""
import numpy as np, wave, os
TX = 22050
rng = np.random.default_rng(7)
saida = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")

def salvar(nome, x):
    x = x / max(1e-9, np.max(np.abs(x))) * 0.8
    dados = (x * 32767).astype("<i2").tobytes()
    with wave.open(os.path.join(saida, nome + ".wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(TX); w.writeframes(dados)

def t(d): return np.arange(int(TX * d)) / TX

def ruido_filtrado(d, brilho):
    r = rng.standard_normal(int(TX * d))
    # passa-baixa simples: média móvel; brilho maior = menos suavização
    k = max(1, int(round(12 / brilho)))
    return np.convolve(r, np.ones(k) / k, mode="same")

def estalo(d=0.12, brilho=3.0, grave=140):
    x = ruido_filtrado(d, brilho) * np.exp(-t(d) * 38)
    x += 0.5 * np.sin(2 * np.pi * grave * t(d)) * np.exp(-t(d) * 45)
    return x

def deslize(d=0.2, brilho=4.0):
    tt = t(d)
    env = np.sin(np.pi * tt / d) ** 2
    return ruido_filtrado(d, brilho) * env

def sino(f, d=0.5, forca=1.0):
    tt = t(d)
    return forca * (np.sin(2*np.pi*f*tt) + 0.4*np.sin(2*np.pi*2*f*tt)) * np.exp(-tt * 7)

def junta(partes, total):
    out = np.zeros(int(TX * total))
    for inicio, p in partes:
        i = int(TX * inicio); out[i:i+len(p)] += p[:len(out)-i]
    return out

salvar("descartar", estalo())
salvar("comprar", deslize(0.22, 4.0))
salvar("pegar", deslize(0.2, 2.5))
salvar("baixar", junta([(0.0, estalo(0.09, 3.5, 160)), (0.09, estalo(0.09, 3.0, 150)), (0.18, estalo(0.12, 2.6, 130))], 0.34))
embaralhar = junta([(0.05 * i, estalo(0.05, 4.5, 200) * (0.5 + 0.5 * rng.random())) for i in range(18)], 1.0)
salvar("embaralhar", embaralhar)
salvar("selecionar", estalo(0.045, 5.0, 300))
salvar("vez", junta([(0.0, sino(880, 0.45, 0.8)), (0.16, sino(1320, 0.5, 0.8))], 0.7))
salvar("vitoria", junta([(0.0, sino(523, 0.5)), (0.14, sino(659, 0.5)), (0.28, sino(784, 0.5)), (0.42, sino(1047, 0.8))], 1.3))
salvar("fim", junta([(0.0, sino(392, 0.5)), (0.2, sino(330, 0.8))], 1.1))
print("ok")


# ---------- sons do Tetris ----------
def nota(f, d, forca=1.0, onda="seno"):
    tt = t(d)
    base = np.sin(2 * np.pi * f * tt)
    if onda == "quadrada":
        base = np.sign(base) * 0.6
    env = np.minimum(1, tt * 400) * np.exp(-tt * (5 / d))
    return forca * base * env

def sequencia(freqs, passo, d, forca=1.0):
    return junta([(i * passo, nota(f, d, forca)) for i, f in enumerate(freqs)], passo * len(freqs) + d)

clique = (ruido_filtrado(0.04, 5.0) * np.exp(-t(0.04) * 90) + 0.7 * nota(1400, 0.04))
salvar("tetris_clique", clique)
salvar("tetris_guia", nota(523, 0.16, 1.0))
salvar("tetris_descer", sequencia([380, 300], 0.03, 0.06))
salvar("tetris_girar", sequencia([700, 940], 0.05, 0.07))
salvar("tetris_bloqueado", nota(110, 0.16, 1.0, "quadrada"))
salvar("tetris_travar", junta([(0.0, estalo(0.16, 1.5, 70)), (0.0, 0.4 * nota(160, 0.12))], 0.16))
salvar("tetris_nivel", sequencia([440, 554, 659], 0.12, 0.3))
def melodia(notas, forca=1.0):
    """notas: lista de (frequência, duração). Onda meio quadrada, tom de aparelhinho."""
    partes, inicio = [], 0.0
    for f, d in notas:
        if f > 0:
            partes.append((inicio, 0.5 * nota(f, d * 0.95, forca, "quadrada") + 0.5 * nota(f, d * 0.95, forca)))
        inicio += d
    return junta(partes, inicio + 0.1)

# Canção folclórica russa, de domínio público, em versão curta para o começo.
salvar("tetris_nova", melodia([(659, .2), (494, .1), (523, .1), (587, .2), (523, .1), (494, .1),
                               (440, .2), (440, .1), (523, .1), (659, .2), (587, .1), (523, .1), (494, .3)]))
salvar("tetris_bomba", junta([(0.0, estalo(0.7, 1.0, 55) * 1.4), (0.05, deslize(0.6, 1.5) * 0.8), (0.0, 0.5 * nota(70, 0.6))], 0.8))
salvar("tetris_nascer", nota(1000, 0.03, 0.4))
print("sons do tetris ok")
salvar("tetris_fim", melodia([(659, .18), (587, .18), (523, .18), (494, .18), (440, .18), (392, .18),
                              (330, .22), (294, .22), (262, .6)]))

# Linha feita: bips rápidos subindo do grave ao agudo, como passar o dedo no teclado, e um "tum" no fim.
ESCALA = [0, 2, 4, 5, 7, 9, 11]
def subida(quantas, passo=0.03, base=220):
    notas = []
    for i in range(quantas):
        grau = ESCALA[i % 7] + 12 * (i // 7)
        notas.append(base * 2 ** (grau / 12))
    corpo = junta([(i * passo, 0.5 * nota(f, 0.05, 0.9, "quadrada") + 0.5 * nota(f, 0.05, 0.9)) for i, f in enumerate(notas)], quantas * passo + 0.1)
    fim = quantas * passo
    return junta([(0.0, corpo), (fim, 0.8 * nota(85, 0.2) + 0.0)], fim + 0.25)

salvar("tetris_linha", subida(8))
salvar("tetris_linha2", subida(12))
salvar("tetris_linha3", subida(16))
salvar("tetris_quatro", subida(24, 0.028, 196))
