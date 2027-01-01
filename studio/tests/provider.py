"""Optional one-request smoke test with synthetic data. No APK or project data leaves the machine."""
import argparse
import json
import os
import urllib.error
import urllib.request


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def check(response):
    choice = response["choices"][0]
    text = choice["message"]["content"].strip()
    if (choice.get("finish_reason", "stop") != "stop" or
            text.count("%1$d") != 1 or "puan" not in text.lower() or len(text) > 64):
        raise ValueError("Beklenen Türkçe metin ve biçim belirteci bulunamadı")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model")
    args = parser.parse_args()
    if not args.model:
        check({"choices": [{"message": {"content": "Puan: %1$d"}}]})
        for answer in ["Score: %1$d", "Puan", "Puan: %1$d %1$d"]:
            try:
                check({"choices": [{"message": {"content": answer}}]})
            except ValueError:
                continue
            raise AssertionError()
        print("Yerel yanıt denetimi geçti. Ağ isteği yapılmadı.")
        return
    token = os.getenv("NVIDIA_API_KEY")
    if not token:
        raise SystemExit("NVIDIA_API_KEY tanımlanmamış.")
    payload = {"model": args.model, "max_tokens": 512, "messages": [
        {"role": "system", "content": "Translate game UI into Turkish. Preserve format codes and whitespace. Return only translated text."},
        {"role": "user", "content": json.dumps({"text": "Score: %1$d", "sourceLanguage": "en", "glossary": "Score → Puan"})}
    ]}
    req = urllib.request.Request("https://integrate.api.nvidia.com/v1/chat/completions",
                                data=json.dumps(payload).encode(),
                                headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"})
    try:
        with urllib.request.build_opener(NoRedirect()).open(req, timeout=45) as response:
            check(json.loads(response.read(131072)))
    except urllib.error.HTTPError as error:
        raise SystemExit(f"Sağlayıcı HTTP {error.code}") from None
    except Exception:
        raise SystemExit("Canlı testte geçerli çeviri alınamadı.") from None
    print("Canlı NVIDIA testi geçti. Türkçe karşılık ve %1$d doğrulandı.")


if __name__ == "__main__":
    main()
