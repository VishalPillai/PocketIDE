class Font:
    def __init__(self, root=None, font=None, name=None, exists=False, **options):
        self.family = options.get('family', 'sans-serif')
        self.size = options.get('size', 12)
        self.weight = options.get('weight', 'normal')
        self.slant = options.get('slant', 'roman')
        self.underline = options.get('underline', 0)
        self.overstrike = options.get('overstrike', 0)
        if font is not None:
            if isinstance(font, (list, tuple)):
                if len(font) > 0: self.family = font[0]
                if len(font) > 1: self.size = font[1]
                if len(font) > 2: self.weight = font[2]
            elif isinstance(font, str):
                self.family = font

    def cget(self, option):
        return getattr(self, option, None)

    def actual(self, option=None):
        d = {
            'family': self.family,
            'size': self.size,
            'weight': self.weight,
            'slant': self.slant,
            'underline': self.underline,
            'overstrike': self.overstrike
        }
        return d.get(option, d) if option else d

    def measure(self, text):
        return len(str(text)) * int(self.size * 0.6)

    def metrics(self, *options):
        d = {'ascent': int(self.size), 'descent': int(self.size * 0.25), 'linespace': int(self.size * 1.25), 'fixed': 0}
        return d
