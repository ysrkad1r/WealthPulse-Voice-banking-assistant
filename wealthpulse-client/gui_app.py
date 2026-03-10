import customtkinter as ctk
import sounddevice as sd
import scipy.io.wavfile as wav
import numpy as np
import threading
import pika
import json
import os
import time
import asyncio
import edge_tts
import pygame
import requests
import uuid
from faster_whisper import WhisperModel
from groq import Groq


# --- AYARLAR ---
GROQ_API_KEY = "YOUR_GROQ_API_KEY" 
RABBIT_HOST = 'localhost'
COMMAND_QUEUE = 'ai_voice_commands'   
RESPONSE_QUEUE = 'ai_voice_responses' # Java'dan gelen

JAVA_AUTH_URL = "http://localhost:8080/api/auth/login" 
JAVA_SUMMARY_URL = "http://localhost:8080/api/accounts/summary"

SAMPLE_RATE = 44100
WHISPER_MODEL_SIZE = "large-v3"
TTS_VOICE = "tr-TR-EmelNeural" # Veya "tr-TR-AhmetNeural"

def load_prompt():
    possible_paths = [os.path.join("prompts", "banking_v2.txt"), "banking_v2.txt"]
    for path in possible_paths:
        if os.path.exists(path):
            with open(path, "r", encoding="utf-8") as f:
                return f.read()
    return "Sen bir banka asistanısın."

SYSTEM_PROMPT = load_prompt()

class BankingApp(ctk.CTk):
    def __init__(self):
        super().__init__()

        self.title("WealthPulse AI - Güvenli Sesli Asistan")
        self.geometry("600x800")
        ctk.set_appearance_mode("Dark")
        ctk.set_default_color_theme("blue")

        # Sistem Değişkenleri
        self.is_recording = False
        self.audio_data = []
        self.whisper_model = None
        self.groq_client = None
        self.publisher_connection = None
        self.publisher_channel = None
        self.jwt_token = None 
        
        # Ekranları Oluştur
        self.login_frame = ctk.CTkFrame(self, fg_color="transparent")
        self.main_frame = ctk.CTkFrame(self, fg_color="transparent")
        
        self.setup_login_ui() # Önce Login Ekranı Kurulur
        self.setup_main_ui()  # Ana Ekran Kurulur ama gizli kalır
        
        # Login ekranını göster
        self.login_frame.pack(fill="both", expand=True)

    # ==========================================
    # --- 1. GİRİŞ (LOGIN) EKRANI ---
    # ==========================================
    def setup_login_ui(self):
        lbl_title = ctk.CTkLabel(self.login_frame, text="WealthPulse Login", font=("Roboto", 28, "bold"), text_color="#3B8ED0")
        lbl_title.pack(pady=(200, 30))

        self.entry_username = ctk.CTkEntry(self.login_frame, placeholder_text="Kullanıcı Adı", width=300, height=40, font=("Roboto", 14))
        self.entry_username.pack(pady=10)

        self.entry_password = ctk.CTkEntry(self.login_frame, placeholder_text="Şifre", show="*", width=300, height=40, font=("Roboto", 14))
        self.entry_password.pack(pady=10)

        self.btn_login = ctk.CTkButton(self.login_frame, text="Sisteme Giriş Yap", width=300, height=45, font=("Roboto", 16, "bold"), command=self.authenticate)
        self.btn_login.pack(pady=20)

        self.lbl_login_status = ctk.CTkLabel(self.login_frame, text="", font=("Roboto", 14))
        self.lbl_login_status.pack(pady=10)

    def authenticate(self):
        username = self.entry_username.get()
        password = self.entry_password.get()

        if not username or not password:
            self.lbl_login_status.configure(text="Lütfen tüm alanları doldurun!", text_color="red")
            return

        self.lbl_login_status.configure(text="Bağlanıyor...", text_color="orange")
        self.update()

        try:
            # Java'ya HTTP POST isteği atıyoruz
            response = requests.post(JAVA_AUTH_URL, json={"username": username, "password": password}, timeout=5)
            
            if response.status_code == 200:
                # Başarılı! Token'ı al ve hafızaya kaydet
                self.jwt_token = response.json().get("token")
                self.lbl_login_status.configure(text="Giriş Başarılı! Sistem Yükleniyor...", text_color="green")
                self.update()
                time.sleep(1)
                
                # Login ekranını gizle, Ana ekranı göster
                self.login_frame.pack_forget()
                self.main_frame.pack(fill="both", expand=True)
                
                # Arka planda yapay zeka modellerini yüklemeye başla
                threading.Thread(target=self.init_system, daemon=True).start()
            else:
                self.lbl_login_status.configure(text="Hata: Yanlış kullanıcı adı veya şifre!", text_color="red")
        
        except requests.exceptions.ConnectionError:
            self.lbl_login_status.configure(text="Java Sunucusuna ulaşılamıyor! (localhost:8080)", text_color="red")
        except Exception as e:
            self.lbl_login_status.configure(text=f"Bilinmeyen Hata: {str(e)}", text_color="red")

    # ==========================================
    # --- 2. ANA EKRAN (GÜNCEL) ---
    # ==========================================
    def setup_main_ui(self):
        self.lbl_status = ctk.CTkLabel(self.main_frame, text="Yapay Zeka Modelleri Yükleniyor...", font=("Roboto", 18, "bold"), text_color="orange")
        self.lbl_status.pack(pady=(15, 5))

        lbl_chat = ctk.CTkLabel(self.main_frame, text="💬 Sohbet & Yanıtlar", font=("Roboto", 12, "bold"), text_color="gray")
        lbl_chat.pack(anchor="w", padx=25)

        self.chat_frame = ctk.CTkScrollableFrame(self.main_frame, width=700, height=250, corner_radius=10) 
        self.chat_frame.pack(pady=5, padx=20, fill="both")

        self.progress = ctk.CTkProgressBar(self.main_frame, width=600, mode="indeterminate", progress_color="#3B8ED0")
        self.progress.pack(pady=(10, 5))
        self.progress.set(0)

        self.btn_mic = ctk.CTkButton(self.main_frame, text="🎤 BAS KONUŞ", width=300, height=60, 
                                     font=("Roboto", 20, "bold"), 
                                     fg_color="green", hover_color="darkgreen",
                                     command=self.toggle_recording, state="disabled")
        self.btn_mic.pack(pady=10)

        lbl_log = ctk.CTkLabel(self.main_frame, text="⚙️ Sistem Konsolu (Logs)", font=("Roboto", 12, "bold"), text_color="gray")
        lbl_log.pack(anchor="w", padx=25)
        
        self.log_box = ctk.CTkTextbox(self.main_frame, height=350, width=700, font=("Consolas", 11), text_color="#00FF41", fg_color="#0D0D0D")
        self.log_box.pack(pady=5, padx=20, fill="both", expand=True)
        self.log("Sesli Arayüz Yüklendi.")

    def log(self, message):
        timestamp = time.strftime("%H:%M:%S")
        self.log_box.insert("end", f"[{timestamp}] {message}\n")
        self.log_box.see("end")

    def add_message(self, sender, text, color):
        bubble = ctk.CTkLabel(self.chat_frame, text=f"{sender}:\n{text}", 
                              fg_color=color, text_color="white", corner_radius=12, 
                              wraplength=500, justify="left", padx=15, pady=8, font=("Roboto", 14))
        if sender == "Sen":
            bubble.pack(pady=5, padx=5, anchor="e")
        else:
            bubble.pack(pady=5, padx=5, anchor="w")
        self.chat_frame.update_idletasks()
        self.chat_frame._parent_canvas.yview_moveto(1.0)

    def init_system(self):
        try:
            self.log(f"Whisper '{WHISPER_MODEL_SIZE}' yükleniyor...")
            self.whisper_model = WhisperModel(WHISPER_MODEL_SIZE, device="cuda", compute_type="float16")
            self.groq_client = Groq(api_key=GROQ_API_KEY)se
            
            threading.Thread(target=self.listen_for_responses, daemon=True).start()

            self.btn_mic.configure(state="normal")
            self.lbl_status.configure(text="Sistem Hazır.", text_color="#028224")
            self.log(f"✅ Sistem Hazır. Aktif Kullanıcı Tokenı Eklendi.")

        except Exception as e:
            self.log(f"❌ KRİTİK HATA: {e}")
            self.lbl_status.configure(text="Sistem Hatası!", text_color="red")

    def get_mq_channel(self):
        # 1. Senaryo: Bağlantı hiç yoksa veya kapanmışsa sıfırdan kur
        if self.publisher_connection is None or self.publisher_connection.is_closed:
            self.log("RabbitMQ bağlantısı kuruluyor/yenileniyor...")
            # heartbeat=600 diyerek RabbitMQ'nun bizi 10 dakika boyunca darlamasını engelliyoruz
            params = pika.ConnectionParameters(host=RABBIT_HOST, heartbeat=600)
            self.publisher_connection = pika.BlockingConnection(params)
            self.publisher_channel = self.publisher_connection.channel()
            self.publisher_channel.queue_declare(queue=COMMAND_QUEUE, durable=True)
        
        # 2. Senaryo: Bağlantı var ama kanal kapanmışsa sadece kanalı yenile
        elif self.publisher_channel is None or self.publisher_channel.is_closed:
            self.log("RabbitMQ kanalı yenileniyor...")
            self.publisher_channel = self.publisher_connection.channel()
            self.publisher_channel.queue_declare(queue=COMMAND_QUEUE, durable=True)

        return self.publisher_channel

    def toggle_recording(self):
        if not self.is_recording:
            self.is_recording = True
            self.audio_data = []
            self.btn_mic.configure(text="🛑 DURDUR", fg_color="red")
            self.lbl_status.configure(text="Dinleniyor...", text_color="red")
            threading.Thread(target=self.record_audio, daemon=True).start()
        else:
            self.is_recording = False
            self.btn_mic.configure(text="⏳ İŞLENİYOR...", state="disabled", fg_color="gray")
            self.progress.start()

    def record_audio(self):
        with sd.InputStream(samplerate=SAMPLE_RATE, channels=1, callback=self.audio_callback):
            while self.is_recording: sd.sleep(100)
        self.process_audio()

    def audio_callback(self, indata, frames, time, status):
        if self.is_recording: self.audio_data.append(indata.copy())

    # ==========================================
    # --- 🧠 YAPAY ZEKA İÇİN BAĞLAM (CONTEXT) ÇEKİCİ ---
    # ==========================================
    def fetch_user_context(self):
        if not self.jwt_token:
            return "Sistem bilgisi yok."
            
        # Kapıdaki görevliye (JwtAuthenticationFilter) pasaportumuzu gösteriyoruz!
        headers = {"Authorization": f"Bearer {self.jwt_token}"}
        
        try:
            response = requests.get(JAVA_SUMMARY_URL, headers=headers, timeout=5)
            if response.status_code == 200:
                data = response.json()
                balances = data.get("balances", {})
                rates = data.get("exchangeRates", {})
                
                # LLM'in anlayacağı dilde dinamik bir prompt hazırlıyoruz
                context_str = "\n\n--- DİKKAT! MÜŞTERİNİN ANLIK FİNANSAL DURUMU ---\n"
                context_str += "Müşterinin Bakiyeleri:\n"
                for currency, amount in balances.items():
                    context_str += f"- {currency}: {amount}\n"
                    
                context_str += "\nBanka Anlık Kurları (Alış/Satış için baz alınacak):\n"
                for currency, rate in rates.items():
                    context_str += f"- {currency}: {rate} TL\n"
                    
                context_str += "--------------------------------------------------\n"
                context_str += "Gelen sesli komutu analiz ederken KESİNLİKLE yukarıdaki bakiyeleri ve kurları hesaba katarak matematiksel hesaplama yap ve JSON'ı ona göre oluştur."
                
                return context_str
            else:
                self.log(f"⚠️ Bağlam çekilemedi. HTTP Status: {response.status_code}")
                return ""
        except Exception as e:
            self.log(f"⚠️ Java API'sine ulaşılamadı: {e}")
            return ""

    def process_audio(self):
        try:
            temp_filename = "temp_command.wav"
            recording = np.concatenate(self.audio_data, axis=0)
            wav.write(temp_filename, SAMPLE_RATE, recording)

            segments, _ = self.whisper_model.transcribe(temp_filename, language="tr", beam_size=5, vad_filter=True)
            text = "".join([s.text for s in segments]).strip()
            
            self.after(0, lambda: self.add_message("Sen", text, "#3B8ED0"))
            self.log(f"Duyulan: {text}")

            if not text: raise Exception("Ses yok")

            # 1. Java'dan anlık finansal tabloyu çek
            self.log("LLM için finansal veriler toplanıyor...")
            dynamic_context = self.fetch_user_context()
            
            # 2. Asıl Sistem Prompt'u ile anlık veriyi birleştir (Prompt Injection)
            final_system_prompt = SYSTEM_PROMPT + dynamic_context
            self.log(f"Enjekte edilen veri boyutu: {len(dynamic_context)} karakter.")

            # 3. Groq'a artık çok daha zeki bir şekilde sor!
            chat = self.groq_client.chat.completions.create(
                messages=[
                    {"role": "system", "content": final_system_prompt}, 
                    {"role": "user", "content": text}
                ],
                model="llama-3.1-8b-instant", 
                temperature=0.0, 
                response_format={"type": "json_object"}
            )
            json_str = chat.choices[0].message.content
            
            # ==========================================
            # 🛡️ THE MAGIC TOUCH: TOKEN EKLENİYOR!
            # ==========================================
            parsed = json.loads(json_str)
            parsed["token"] = self.jwt_token 

            #Her sese ozel UUID (seri no) / aynı isteğin birden fazla kez atılmasına karşın önlem 
            parsed["command_id"] = str(uuid.uuid4())

            # Yeniden JSON string formatına çevir
            final_json_str = json.dumps(parsed, ensure_ascii=False)
            # ==========================================

            self.log(f"LLM Niyeti: {parsed.get('islem_tipi')}")
            self.log("Güvenlik Pasaportu (Token) eklendi, mesaj RabbitMQ'ya gönderiliyor...")

            try:
                # Akıllı yöneticiden kanalı iste ve mesajı fırlat
                channel = self.get_mq_channel()
                channel.basic_publish(
                    exchange='', routing_key=COMMAND_QUEUE, body=final_json_str,
                    properties=pika.BasicProperties(delivery_mode=2)
                )
                print("Bağlantı başarılı!")
            except (pika.exceptions.ConnectionClosedByBroker, pika.exceptions.StreamLostError, Exception) as mq_err:
                self.log(f"⚠️ Bağlantı kopmuş ({mq_err}), anında yeniden deneniyor...")
                
                # Eğer 10053 hatası veya timeout yediysek:
                # Eskisini çöpe at, yöneticiden yeni kanal iste ve tekrar dene
                self.publisher_connection = None 
                channel = self.get_mq_channel()
                channel.basic_publish(
                    exchange='', routing_key=COMMAND_QUEUE, body=final_json_str,
                    properties=pika.BasicProperties(delivery_mode=2)
                )

            self.lbl_status.configure(text="Sunucu Bekleniyor...", text_color="cyan")

        except Exception as e:
            err_msg = str(e)
            self.log(f"Hata: {err_msg}")
            self.after(0, lambda m=err_msg: self.add_message("Sistem", f"Hata: {m}", "red"))
        finally:
            self.after(0, lambda: self.reset_ui())

    def reset_ui(self):
        self.progress.stop()
        self.btn_mic.configure(text="🎤 BAS KONUŞ", state="normal", fg_color="green")

    # --- CEVAP DİNLEYİCİ VE TTS AYNEN KALIYOR ---
    def listen_for_responses(self):
        try:
            conn = pika.BlockingConnection(pika.ConnectionParameters(host=RABBIT_HOST))
            ch = conn.channel()
            ch.queue_declare(queue=RESPONSE_QUEUE, durable=True)

            def callback(ch, method, properties, body):
                try:
                    response = json.loads(body)
                    msg = response.get("message", "")
                    self.log(f"📩 SERVER: {msg}")
                    self.after(0, lambda: self.handle_response(msg))
                    threading.Thread(target=self.play_tts_thread, args=(msg,), daemon=True).start()
                except Exception as e:
                    print(e)

            ch.basic_consume(queue=RESPONSE_QUEUE, on_message_callback=callback, auto_ack=True)
            ch.start_consuming()
        except Exception as e:
            self.log(f"Listener Hatası: {e}")

    def handle_response(self, message):
        self.add_message("Banka", message, "#039B36")
        self.lbl_status.configure(text="İşlem Tamamlandı.", text_color="green")

    def play_tts_thread(self, text):
        try:
            output_file = "response_audio.mp3"
            async def generate():
                communicate = edge_tts.Communicate(text, TTS_VOICE)
                await communicate.save(output_file)
            asyncio.run(generate())

            pygame.mixer.init()
            pygame.mixer.music.load(output_file)
            pygame.mixer.music.play()
            while pygame.mixer.music.get_busy():
                pygame.time.Clock().tick(10)
            pygame.mixer.quit()
            
            try: os.remove(output_file)
            except: pass
        except Exception as e:
            self.log(f"TTS Hatası: {e}")

if __name__ == "__main__":
    app = BankingApp()
    app.mainloop()