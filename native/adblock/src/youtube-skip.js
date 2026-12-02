(() => {
    if (location.hostname !== 'youtube.com' && !location.hostname.endsWith('.youtube.com')) return;
    let watchedButton;
    let scheduled = false;
    const skip = () => {
        scheduled = false;
        const player = document.getElementById('movie_player');
        if (!player || !player.classList.contains('ad-showing')) {
            watchedButton = undefined;
            return;
        }
        const button = player.querySelector('.ytp-skip-ad-button, .ytp-ad-skip-button-modern, .ytp-ad-skip-button');
        if (button && button !== watchedButton && !button.disabled && button.getClientRects().length) {
            watchedButton = button;
            button.click();
        }
    };
    new MutationObserver(() => {
        if (!scheduled) {
            scheduled = true;
            requestAnimationFrame(skip);
        }
    }).observe(document, {
        subtree: true, childList: true, attributes: true,
        attributeFilter: ['class', 'style', 'disabled', 'hidden']
    });
    skip();
})();
