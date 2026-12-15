(() => {
    const canvas = document.getElementById("weather-canvas");
    const modeSelect = document.getElementById("weather-mode");
    if (!canvas || !modeSelect) return;

    const context = canvas.getContext("2d");
    if (!context) return;

    const storageKey = "ongoWeatherMode";
    let mode = "off";
    let frameId = null;
    let previousFrameAt = 0;
    let particles = [];

    function resizeCanvas() {
        const pixelRatio = Math.min(window.devicePixelRatio || 1, 2);
        canvas.width = Math.round(window.innerWidth * pixelRatio);
        canvas.height = Math.round(window.innerHeight * pixelRatio);
        canvas.style.width = `${window.innerWidth}px`;
        canvas.style.height = `${window.innerHeight}px`;
        context.setTransform(pixelRatio, 0, 0, pixelRatio, 0, 0);
    }

    function createParticle() {
        const width = window.innerWidth;
        const height = window.innerHeight;
        if (mode === "snow") {
            const radius = 1 + Math.random() * 2.8;
            return {
                x: Math.random() * width,
                y: Math.random() * height,
                radius,
                speed: 20 + Math.random() * 55,
                drift: (Math.random() - 0.5) * 24,
                phase: Math.random() * Math.PI * 2
            };
        }
        return {
            x: Math.random() * (width + 120),
            y: Math.random() * height,
            length: 10 + Math.random() * 18,
            speed: 420 + Math.random() * 420
        };
    }

    function stopAnimation() {
        if (frameId !== null) cancelAnimationFrame(frameId);
        frameId = null;
        previousFrameAt = 0;
        particles = [];
        context.clearRect(0, 0, window.innerWidth, window.innerHeight);
    }

    function drawFrame(timestamp) {
        if (mode === "off") {
            stopAnimation();
            return;
        }

        const deltaSeconds = previousFrameAt
            ? Math.min((timestamp - previousFrameAt) / 1000, 0.05)
            : 0;
        previousFrameAt = timestamp;
        const width = window.innerWidth;
        const height = window.innerHeight;
        const targetCount = Math.min(180, Math.max(50, Math.round(width * height / 9000)));
        while (particles.length < targetCount) particles.push(createParticle());
        if (particles.length > targetCount) particles.length = targetCount;
        context.clearRect(0, 0, width, height);

        if (mode === "snow") {
            context.fillStyle = "rgba(255,255,255,0.62)";
            particles.forEach(particle => {
                particle.y += particle.speed * deltaSeconds;
                particle.x += (particle.drift + Math.sin(timestamp / 1200 + particle.phase) * 10) * deltaSeconds;
                if (particle.y > height + particle.radius) {
                    particle.y = -particle.radius;
                    particle.x = Math.random() * width;
                }
                if (particle.x < -particle.radius) particle.x = width + particle.radius;
                if (particle.x > width + particle.radius) particle.x = -particle.radius;
                context.beginPath();
                context.arc(particle.x, particle.y, particle.radius, 0, Math.PI * 2);
                context.fill();
            });
        } else {
            context.strokeStyle = "rgba(190,220,255,0.28)";
            context.lineWidth = 1;
            context.beginPath();
            particles.forEach(particle => {
                particle.y += particle.speed * deltaSeconds;
                particle.x -= particle.speed * 0.16 * deltaSeconds;
                if (particle.y > height + particle.length || particle.x < -30) {
                    particle.y = -particle.length;
                    particle.x = Math.random() * (width + 120);
                }
                context.moveTo(particle.x, particle.y);
                context.lineTo(particle.x - particle.length * 0.16, particle.y + particle.length);
            });
            context.stroke();
        }
        frameId = requestAnimationFrame(drawFrame);
    }

    function setMode(value) {
        mode = ["off", "snow", "rain"].includes(value) ? value : "off";
        localStorage.setItem(storageKey, mode);
        stopAnimation();
        if (mode !== "off") frameId = requestAnimationFrame(drawFrame);
    }

    resizeCanvas();
    const savedMode = localStorage.getItem(storageKey) || "off";
    modeSelect.value = ["off", "snow", "rain"].includes(savedMode) ? savedMode : "off";
    setMode(modeSelect.value);
    modeSelect.addEventListener("change", event => setMode(event.target.value));
    window.addEventListener("resize", resizeCanvas);
})();
