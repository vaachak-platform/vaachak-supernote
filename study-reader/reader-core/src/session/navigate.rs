//! Where the reader is, and what is under their finger (RR11, RR6).
//!
//! Gestures and jumps move the position; the outline and page links say where they can go. The text
//! queries — word at a point, text in a rect, the line span — go through [`view_transform`], which
//! is the inverse of the fit map the render path applied, so a tap in viewport space lands on the
//! right glyph in page space.

use super::*;

impl ReaderSession {
    /// The `[start, end]` reflow-stable anchor pair a selection rectangle covers on `page`, for a
    /// reflowable document — the Digest/highlight locator (RR11-FR4 / #46). `None` for fixed-layout
    /// PDF or an empty selection; the caller falls back to a page anchor.
    #[must_use]
    pub fn selection_pins(
        &self,
        page: usize,
        rect: NormRect,
    ) -> Option<(crate::position::PinPosition, crate::position::PinPosition)> {
        let mapped = self
            .view_transform()
            .map_or(rect, |t| view_to_page_rect(rect, t));
        self.document.selection_pins(page, mapped)
    }

    /// Capture source pins using the same viewport transform as the line-span text query.
    #[must_use]
    pub fn line_span_pins(
        &self,
        page: usize,
        start: (f32, f32),
        end: (f32, f32),
    ) -> Option<(crate::position::PinPosition, crate::position::PinPosition)> {
        if page != self.page
            || self.zoom > 1.0 + 1e-3
            || ![start.0, start.1, end.0, end.1]
                .iter()
                .all(|v| v.is_finite())
        {
            return None;
        }
        let (start, end) = self.view_transform().map_or((start, end), |t| {
            (view_to_page_pt(start, t), view_to_page_pt(end, t))
        });
        self.document.line_span_pins(page, start, end)
    }

    /// Capture exact fixed PDF glyph indices using the current fitted viewport only.
    pub fn study_fixed_range(
        &self,
        page: usize,
        rect: NormRect,
        line_span: bool,
    ) -> Option<String> {
        if page != self.page
            || self.crop_auto
            || self.zoom > 1.0 + 1e-3
            || ![rect.x0, rect.y0, rect.x1, rect.y1]
                .iter()
                .all(|v| v.is_finite())
        {
            return None;
        }
        // Mapping both endpoints independently preserves the lift direction of a line span.
        let mapped = if let Some(t) = self.view_transform() {
            let (x0, y0) = view_to_page_pt((rect.x0, rect.y0), t);
            let (x1, y1) = view_to_page_pt((rect.x1, rect.y1), t);
            NormRect { x0, y0, x1, y1 }
        } else {
            rect
        };
        self.document.study_fixed_range(page, mapped, line_span)
    }

    /// Check exact excerpt and destination ink before changing page; return viewport boxes.
    pub fn study_restore_fixed_range(
        &mut self,
        locator: &str,
    ) -> CoreResult<Option<TextSelection>> {
        let Some((page, selection)) = self.document.study_restore_fixed_range(locator) else {
            return Ok(None);
        };
        if page >= self.page_count() || self.crop_auto || self.zoom > 1.0 + 1e-3 {
            return Ok(None);
        }
        self.study_jump_to_page_checked(page)?;
        Ok(Some(match self.view_transform() {
            Some(t) => map_selection_to_view(selection, t),
            None => selection,
        }))
    }

    /// Reconstruct the first visible page of a checked EPUB range, possibly repaginated.
    pub fn study_restore_reflow_range(
        &mut self,
        locator: &str,
    ) -> CoreResult<Option<TextSelection>> {
        if locator.len() > 8192 || self.zoom > 1.0 + 1e-3 || self.crop_auto {
            return Ok(None);
        }
        let Some(json) = locator.strip_prefix("range:") else {
            return Ok(None);
        };
        let range: crate::position::PageRange = serde_json::from_str(json)
            .map_err(|e| CoreError::CorruptDocument(format!("source range: {e}")))?;
        let Some((page, selection)) = self.document.study_restore_reflow_range(&range) else {
            return Ok(None);
        };
        if page >= self.page_count() {
            return Ok(None);
        }
        self.study_jump_to_page_checked(page)?;
        Ok(Some(match self.view_transform() {
            Some(t) => map_selection_to_view(selection, t),
            None => selection,
        }))
    }

    /// Apply a navigation gesture: move the position (clamped at the document ends), then
    /// delegate to the policy's `on_page_turn` for the refresh stream (Amendment 6).
    ///
    /// At a boundary (next on the last page, prev on the first) the position does not move,
    /// but the policy is still asked so the panel repaints consistently. Returns the
    /// command stream for the shell to execute.
    pub fn on_gesture(&mut self, gesture: Gesture) -> Vec<RefreshCommand> {
        let last = self.page_count().saturating_sub(1);
        let prev = self.page;
        match gesture {
            Gesture::NextPage => {
                if self.page < last {
                    self.page += 1;
                }
            }
            Gesture::PrevPage => {
                self.page = self.page.saturating_sub(1);
            }
        }
        if self.page != prev {
            self.load_ink_for_current_page();
        }
        let page_rect = Rect::full(self.viewport.width, self.viewport.height);
        self.policy.on_page_turn(page_rect)
    }

    /// Jump to an absolute page index, clamped to `[0, page_count)`, then delegate to the
    /// policy's `on_page_turn` for the refresh stream (RR11-FR1). Used by TOC/scrubber jumps.
    pub fn jump_to_page(&mut self, page: usize) -> Vec<RefreshCommand> {
        let last = self.page_count().saturating_sub(1);
        let prev = self.page;
        self.page = page.min(last);
        if self.page != prev {
            self.load_ink_for_current_page();
        }
        let page_rect = Rect::full(self.viewport.width, self.viewport.height);
        self.policy.on_page_turn(page_rect)
    }

    /// Checked Study navigation: save outgoing edits, then read the destination before moving.
    /// No transient read failure can substitute an empty layer for stored annotations.
    pub fn study_jump_to_page_checked(&mut self, page: usize) -> CoreResult<Vec<RefreshCommand>> {
        if !self.study_ink_bound {
            return Ok(self.jump_to_page(page));
        }
        self.study_prepare_navigation()?;
        let target = page.min(self.page_count().saturating_sub(1));
        if target != self.page {
            let layer = match &self.ink {
                Some(store) => store.load_page(target)?,
                None => InkLayer::new(),
            };
            self.page = target;
            self.layer_page = target;
            self.layer = layer;
            self.reset_view_for_page_turn();
        }
        let page_rect = Rect::full(self.viewport.width, self.viewport.height);
        Ok(self.policy.on_page_turn(page_rect))
    }

    pub fn study_on_gesture_checked(
        &mut self,
        gesture: Gesture,
    ) -> CoreResult<Vec<RefreshCommand>> {
        let target = match gesture {
            Gesture::NextPage => self.page.saturating_add(1),
            Gesture::PrevPage => self.page.saturating_sub(1),
        };
        self.study_jump_to_page_checked(target)
    }

    /// The document outline (RR11-FR2), a pass-through to [`Document::toc`].
    #[must_use]
    pub fn toc(&self) -> Vec<TocEntry> {
        self.document.toc()
    }

    /// Content anchor at the start of the current rendered EPUB page.
    pub fn study_page_pin(&self) -> String {
        self.document
            .page_pin(self.page)
            .map(|pin| pin.to_json())
            .unwrap_or_default()
    }

    /// Resolve an engine-native anchor against the current pagination; no page-number fallback.
    pub fn study_jump_pin(&mut self, json: &str) -> CoreResult<bool> {
        if json.len() > 8192 {
            return Err(CoreError::InvalidArgument(
                "source pin exceeds limit".into(),
            ));
        }
        // `range:` carries the inclusive first/last glyph endpoints returned by selection_pins.
        // Validate both endpoints before changing page or loading a different ink partition.
        let pin = if let Some(range_json) = json.strip_prefix("range:") {
            let range: crate::position::PageRange = serde_json::from_str(range_json)
                .map_err(|e| CoreError::CorruptDocument(format!("source range: {e}")))?;
            if range.start.chapter_index != range.end.chapter_index
                || range.start.chapter_id != range.end.chapter_id
                || range.start > range.end
                || self.document.study_resolve_pin(&range.end).is_none()
            {
                return Ok(false);
            }
            range.start
        } else {
            crate::position::PinPosition::from_json(json)?
        };
        let Some(page) = self.document.study_resolve_pin(&pin) else {
            return Ok(false);
        };
        if page >= self.page_count() {
            return Ok(false);
        }
        self.study_jump_to_page_checked(page)?;
        Ok(true)
    }

    /// The clickable links on `page`, normalized to the rendered page (RR11-FR3) — a
    /// pass-through to [`Document::page_links`]. The shell hit-tests a tap against these.
    #[must_use]
    pub fn page_links(&self, page: usize) -> Vec<PageLink> {
        self.document.page_links(page)
    }

    /// The word under the normalized point `(x, y)` on `page` (RR11 / dictionary tap) — a
    /// pass-through to [`Document::word_at`]. The shell speaks **viewport-normalized** coords (where
    /// it renders + reads touch); the text layer speaks **page-normalized** coords. When the page is
    /// letterboxed in the viewport these differ, so map the input down to page space and the result
    /// boxes back up to viewport space (RR11 — see [`Self::view_transform`]).
    #[must_use]
    pub fn word_at(&self, page: usize, x: f32, y: f32) -> Option<TextSelection> {
        match self.view_transform() {
            Some(t) => {
                let (px, py) = view_to_page_pt((x, y), t);
                self.document
                    .word_at(page, px, py)
                    .map(|s| map_selection_to_view(s, t))
            }
            None => self.document.word_at(page, x, y),
        }
    }

    /// The text within the normalized `rect` on `page` (RR11 / drag-highlight) — viewport↔page mapped
    /// like [`Self::word_at`].
    #[must_use]
    pub fn text_in_rect(&self, page: usize, rect: NormRect) -> TextSelection {
        match self.view_transform() {
            Some(t) => map_selection_to_view(
                self.document.text_in_rect(page, view_to_page_rect(rect, t)),
                t,
            ),
            None => self.document.text_in_rect(page, rect),
        }
    }

    /// Reading-order selection a drag sweeps from `start` to `end` on `page` (RR11 / multi-line
    /// drag) — viewport↔page mapped like [`Self::word_at`].
    #[must_use]
    pub fn text_line_span(&self, page: usize, start: (f32, f32), end: (f32, f32)) -> TextSelection {
        match self.view_transform() {
            Some(t) => map_selection_to_view(
                self.document.text_line_span(
                    page,
                    view_to_page_pt(start, t),
                    view_to_page_pt(end, t),
                ),
                t,
            ),
            None => self.document.text_line_span(page, start, end),
        }
    }

    /// The page→viewport affine `(sx, ox, sy, oy)` for the current fit render (RR11), or `None` when
    /// text coords already equal viewport coords. Returns `None` for the render paths this fit map
    /// doesn't model — pinch-zoom (`zoom > 1`, uses `render_zoom`) and auto-crop (uses
    /// `render_cropped`) — so those fall back to the untransformed pass-through.
    fn view_transform(&self) -> Option<(f32, f32, f32, f32)> {
        // Pinch-zoom renders via render_zoom (different geometry) — skip; fit + auto-crop are both
        // handled by passing the active crop region (matching render_fit_or_crop's choice).
        if self.zoom > 1.0 + 1e-3 {
            return None;
        }
        let crop = if self.crop_auto {
            self.cached_crop_bbox(self.page)
                .map(|b| self.expand_crop(b))
        } else {
            None
        };
        self.document.page_fit_transform(
            self.page,
            self.viewport.width,
            self.viewport.height,
            self.fit_mode,
            self.pan_x,
            self.pan_y,
            crop,
        )
    }

    /// Find `query` on `page` (RR2 in-document search) — a pass-through to
    /// [`Document::search_page`]. The shell drives the scan page-by-page so it stays memory-bounded.
    #[must_use]
    pub fn search_page(&self, page: usize, query: &str) -> Vec<crate::document::SearchMatch> {
        self.document.search_page(page, query)
    }

    /// Navigate to a TOC entry's target page (RR11-AC1). An unresolved entry (no
    /// `target_page`) does not move and returns no refresh commands.
    pub fn jump_to_toc(&mut self, entry: &TocEntry) -> Vec<RefreshCommand> {
        match entry.target_page {
            Some(page) => self.jump_to_page(page),
            None => Vec::new(),
        }
    }
}
