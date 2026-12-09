FROM node:20-alpine

RUN apk add --no-cache git python3 py3-pip && \
    git config --global user.name "backup-bot" && \
    git config --global user.email "backup@raxxosint.local"

WORKDIR /app

COPY package*.json ./
RUN npm ci --omit=dev && npm cache clean --force

COPY requirements.txt ./
RUN pip3 install --no-cache-dir --break-system-packages -r requirements.txt

COPY . .

EXPOSE 10000

CMD ["node", "telegram_bot.js"]
