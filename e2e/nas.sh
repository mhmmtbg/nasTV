#!/bin/bash
# Sahte NAS: gerçek ada sahip, içi test deseni olan küçük videolarla bir SMB paylaşımı.
set -e
R=/srv/nas/plex
sudo mkdir -p $R && sudo chown -R $USER /srv/nas
sudo apt-get update -q >/dev/null; sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -q samba smbclient ffmpeg >/tmp/apt.log 2>&1 || { tail -5 /tmp/apt.log; exit 1; }
ffmpeg -v error -y -f lavfi -i testsrc2=s=1280x720:r=24 -f lavfi -i sine=440:r=48000 -t 400 \
  -c:v libx264 -preset ultrafast -crf 34 -pix_fmt yuv420p -g 48 -c:a aac -ac 2 -metadata:s:a:0 language=eng /srv/nas/a.mkv
ffmpeg -v error -y -f lavfi -i testsrc2=s=3840x1600:r=24000/1001 -f lavfi -i sine=330:r=48000 -t 12 \
  -c:v libx265 -preset ultrafast -x265-params "log-level=error:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:hdr10=1" \
  -pix_fmt yuv420p10le -c:a eac3 -ac 6 -metadata:s:a:0 language=eng /srv/nas/h.mkv
truncate -s '>30M' /srv/nas/a.mkv /srv/nas/h.mkv  # 20 MB altı örnek dosya sayılıyor
F=$R/Filmler; D=$R/Diziler; mkdir -p $F $D
while IFS= read -r n; do mkdir -p "$F/${n%% \[*}"; ln "/srv/nas/a.mkv" "$F/${n%% \[*}/$(echo "$n" | tr ' ' '.' | tr -d '()[]').1080p.BluRay.x264.mkv"; done <<'L'
Inception (2010)
Interstellar (2014)
The Dark Knight (2008)
Blade Runner 2049 (2017)
Arrival (2016)
Mad Max Fury Road (2015)
The Matrix (1999)
Parasite (2019)
Whiplash (2014)
Spirited Away (2001)
The Grand Budapest Hotel (2014)
Oppenheimer (2023)
Gladiator (2000)
The Godfather (1972)
Pulp Fiction (1994)
Knives Out (2019)
Everything Everywhere All at Once (2022)
Kis Uykusu (2014)
Her (2013)
No Country for Old Men (2007)
The Prestige (2006)
Ratatouille (2007)
How to Train Your Dragon (2010)
Top Gun Maverick (2022)
L
mkdir -p "$F/Dune Part Two (2024)"; ln /srv/nas/h.mkv "$F/Dune Part Two (2024)/Dune.Part.Two.2024.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.H265.mkv"
ep(){ mkdir -p "$D/$1/Season $2"; for e in $(seq 1 $3); do ln /srv/nas/a.mkv "$D/$1/Season $2/$(echo $1|tr ' ' '.').S0$2E$(printf %02d $e).1080p.WEB.h264.mkv"; done; }
ep Silo 1 10; ep Silo 2 10; ep Severance 1 9; ep Severance 2 10; ep "Breaking Bad" 1 7; ep Chernobyl 1 5; ep "The Last of Us" 1 9; ep "Better Call Saul" 1 10; ep Dark 1 10; ep Arcane 1 9
cat > "$F/Inception (2010)/Inception.2010.1080p.BluRay.x264.tr.srt" <<'S'
1
00:00:01,000 --> 00:06:30,000
Bir fikir virüs gibidir.
Dirençli ve çok bulaşıcıdır.
S
cat > /tmp/smb.conf <<S
[global]
map to guest = Bad User
guest account = $USER
server min protocol = SMB2
log level = 1
[Public]
path = /srv/nas
guest ok = yes
read only = no
force user = $USER
S
sudo systemctl stop smbd nmbd 2>/dev/null || true
sudo cp /tmp/smb.conf /etc/samba/smb.conf; sudo smbd -D
sleep 1; smbclient -N //127.0.0.1/Public -c 'ls plex/Filmler/*' | head -4 || true
